package com.shunyalink.safety.job;

import com.shunyalink.safety.SecurityState;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * The scan queue (ADR 0031, plan PR 3) against real PostgreSQL 17, the version production runs.
 *
 * <p>Every connection here uses a 2-connection pool, on purpose tighter than production's 4 (ADR 0062), and a
 * session time zone of UTC+14: a comparison that silently depends on the session's zone gives a wrong answer here
 * instead of passing by luck.
 * Lease expiry and backoff are moved forward with SQL ("time travel") rather than waited for.
 */
class ScanQueueIntegrationTest {

    @SuppressWarnings("resource") // stopped in @AfterAll
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
    private static final Duration LEASE = Duration.ofMinutes(2);

    private static HikariDataSource pool;
    private static JdbcTemplate jdbc;

    private final List<HikariDataSource> extraPools = new ArrayList<>();
    private final List<ScanWorker> workers = new ArrayList<>();
    private SimpleMeterRegistry metrics;
    private ScanJobRepository jobs;

    @BeforeAll
    static void migrate() {
        POSTGRES.start();
        pool = newPool(2);
        jdbc = new JdbcTemplate(pool);
        Flyway.configure().dataSource(pool).locations("classpath:db/migration").load().migrate();
    }

    @AfterAll
    static void stop() {
        pool.close();
        POSTGRES.stop();
    }

    @BeforeEach
    void cleanQueue() {
        jdbc.execute("TRUNCATE urls RESTART IDENTITY CASCADE");
        metrics = new SimpleMeterRegistry();
        jobs = new ScanJobRepository(jdbc, new DataSourceTransactionManager(pool), 3);
    }

    @AfterEach
    void stopWorkers() {
        workers.forEach(ScanWorker::stop);
        extraPools.forEach(HikariDataSource::close);
    }

    // ─── the happy path ───

    @Test
    void aJob_isClaimedScannedAndPublished_withItsEvidence() {
        long link = link("ok");
        assertThat(jobs.enqueue(link, ScanTrigger.CREATED)).isTrue();

        JobOutcome outcome = processor(new FakeStage(target -> allowed())).process(claimOne());

        assertThat(outcome).isEqualTo(JobOutcome.PUBLISHED);
        Map<String, Object> url = urlRow(link);
        assertThat(url).containsEntry("security_state", "ALLOWED").containsEntry("security_version", 1L)
                .containsEntry("status", "ACTIVE");
        assertThat(url.get("last_assessed_at")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT verdict_valid_until - now() BETWEEN interval '23 hours 59 minutes' "
                + "AND interval '24 hours' FROM urls WHERE id = ?", Boolean.class, link)).isTrue();

        assertThat(jobRow(link)).containsEntry("state", "SUCCEEDED").containsEntry("attempts", 1)
                .containsEntry("lease_token", null).containsEntry("lease_until", null);
        assertThat(jdbc.queryForMap("SELECT decision, policy_version, reason_codes::text AS reasons, "
                + "evidence->>'fake' AS fake, provider FROM link_scan_result WHERE url_id = ?", link))
                .containsEntry("decision", "ALLOWED").containsEntry("policy_version", "test")
                .containsEntry("reasons", "[\"FAKE_CLEAN\"]").containsEntry("fake", "true")
                .containsEntry("provider", "fake");
        assertThat(count("shunyalink.linkguard.scan.jobs", "PUBLISHED")).isEqualTo(1);
    }

    @Test
    void aBlockedVerdict_isMirroredAsFlagged_soTheRollbackBuildStillBlocks() {
        long link = link("bad");
        jobs.enqueue(link, ScanTrigger.CREATED);

        processor(new FakeStage(target -> verdict(SecurityState.BLOCKED))).process(claimOne());

        assertThat(urlRow(link)).containsEntry("security_state", "BLOCKED").containsEntry("status", "FLAGGED")
                .containsEntry("verdict_valid_until", null);
    }

    @Test
    void aScan_neverLiftsABlock_butItsResultIsStillRecorded() {
        long link = link("blocked");
        jdbc.update("UPDATE urls SET security_state = 'BLOCKED', status = 'FLAGGED', security_version = 4 WHERE id = ?", link);
        jobs.enqueue(link, ScanTrigger.SCHEDULED);

        assertThat(processor(new FakeStage(target -> allowed())).process(claimOne())).isEqualTo(JobOutcome.PUBLISHED);

        assertThat(urlRow(link)).containsEntry("security_state", "BLOCKED").containsEntry("status", "FLAGGED")
                .containsEntry("security_version", 5L).containsEntry("verdict_valid_until", null);
        assertThat(jdbc.queryForObject("SELECT decision FROM link_scan_result WHERE url_id = ?", String.class, link))
                .isEqualTo("ALLOWED");
    }

    // ─── at most one outstanding job per destination ───

    @Test
    void enqueuingTwice_isANoOp_untilTheFirstJobFinishes() {
        long link = link("dup");

        assertThat(jobs.enqueue(link, ScanTrigger.CREATED)).isTrue();
        assertThat(jobs.enqueue(link, ScanTrigger.MANUAL)).as("while queued").isFalse();
        ClaimedJob running = claimOne();
        assertThat(jobs.enqueue(link, ScanTrigger.MANUAL)).as("while running").isFalse();
        assertThat(jobCount(link)).isEqualTo(1);

        processor(new FakeStage(target -> allowed())).process(running);
        assertThat(jobs.enqueue(link, ScanTrigger.SCHEDULED)).as("after it finished").isTrue();
        assertThat(jobCount(link)).isEqualTo(2);
    }

    @Test
    void aNewDestination_getsItsOwnJob_andEnqueuingAMissingLinkDoesNothing() {
        long link = link("moved");
        jobs.enqueue(link, ScanTrigger.CREATED);
        jdbc.update("UPDATE urls SET long_url = 'https://example.com/elsewhere', destination_version = 2 WHERE id = ?", link);

        assertThat(jobs.enqueue(link, ScanTrigger.CREATED)).isTrue();
        assertThat(jdbc.queryForList("SELECT destination_version FROM link_scan_job WHERE url_id = ? ORDER BY id",
                Integer.class, link)).containsExactly(1, 2);
        assertThat(jobs.enqueue(9_999_999L, ScanTrigger.CREATED)).isFalse();
    }

    // ─── replicas, crashes and late workers ───

    @Test
    void twoWorkersOnOneQueue_scanEachJobOnce_andPublishEachOnce() {
        int count = 60;
        for (int i = 0; i < count; i++) {
            jobs.enqueue(link("w" + i), ScanTrigger.CREATED);
        }
        Map<Long, AtomicInteger> scans = new ConcurrentHashMap<>();
        Function<ScanStage.Target, ScanVerdict> work = target -> {
            scans.computeIfAbsent(target.urlId(), id -> new AtomicInteger()).incrementAndGet();
            return allowed();
        };

        // Two replicas: each its own 2-connection pool, its own worker, polling as fast as it can
        ScanWorker first = worker(new FakeStage(work), 3, Duration.ofMillis(5), ownPool());
        ScanWorker second = worker(new FakeStage(work), 3, Duration.ofMillis(5), ownPool());
        first.start();
        second.start();

        await().atMost(Duration.ofSeconds(60)).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM link_scan_job WHERE state = 'SUCCEEDED'", Integer.class) == count);

        assertThat(scans).hasSize(count);
        assertThat(scans.values()).allSatisfy(n -> assertThat(n.get()).as("scans of one job").isEqualTo(1));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_scan_result", Integer.class)).isEqualTo(count);
        assertThat(jdbc.queryForList("SELECT DISTINCT security_version FROM urls", Long.class)).containsExactly(1L);
    }

    @Test
    void aWorkerThatDiesAfterClaiming_losesTheJobWhenItsLeaseExpires_andItsLateResultIsRejected() throws Exception {
        long link = link("crash");
        jobs.enqueue(link, ScanTrigger.CREATED);

        // Worker A claims the job, then hangs mid-scan (as good as dead: it holds the lease and does nothing)
        CountDownLatch aMayFinish = new CountDownLatch(1);
        FakeStage hanging = new FakeStage(target -> verdict(SecurityState.REVIEW)).gatedBy(aMayFinish);
        ScanWorker a = worker(hanging, 1, Duration.ofHours(1), pool);
        assertThat(a.pollOnce()).isEqualTo(1);
        hanging.awaitEntered(1);

        // Worker B finds nothing while A's lease runs
        ScanWorker b = worker(new FakeStage(target -> allowed()), 1, Duration.ofHours(1), pool);
        assertThat(b.pollOnce()).isZero();

        // The lease expires: B claims the job (attempt 2, a new token) and publishes
        expireLeases();
        assertThat(b.pollOnce()).isEqualTo(1);
        await().atMost(Duration.ofSeconds(10)).until(() -> "SUCCEEDED".equals(jobRow(link).get("state")));
        assertThat(jobRow(link)).containsEntry("attempts", 2);

        // A wakes up and tries to publish with its stale token: rejected, nothing written
        aMayFinish.countDown();
        await().atMost(Duration.ofSeconds(10)).until(() -> count("shunyalink.linkguard.scan.jobs", "LEASE_LOST") == 1);
        assertThat(jdbc.queryForList("SELECT decision FROM link_scan_result WHERE url_id = ?", String.class, link))
                .containsExactly("ALLOWED");
        assertThat(urlRow(link)).containsEntry("security_state", "ALLOWED").containsEntry("security_version", 1L);
    }

    /**
     * The narrow race the lease token exists for: the job is still RUNNING (its new owner is mid-scan) when the old
     * owner finishes. Job state alone can't tell them apart; only the token can.
     */
    @Test
    void aStaleToken_cannotPublishRescheduleOrFail_whileTheNewOwnerIsStillScanning() {
        long link = link("stale");
        jobs.enqueue(link, ScanTrigger.CREATED);
        ClaimedJob first = claimOne();
        expireLeases();
        ClaimedJob second = claimOne();
        assertThat(second.leaseToken()).isNotEqualTo(first.leaseToken());

        assertThat(jobs.publish(first, verdict(SecurityState.REVIEW))).isEqualTo(JobOutcome.LEASE_LOST);
        assertThat(jobs.retryOrFail(first, "LATE", Duration.ZERO)).isEqualTo(JobOutcome.LEASE_LOST);
        assertThat(jobRow(link)).containsEntry("state", "RUNNING").containsEntry("lease_token", second.leaseToken());
        assertThat(urlRow(link)).containsEntry("security_state", "LEGACY");

        assertThat(jobs.publish(second, allowed())).isEqualTo(JobOutcome.PUBLISHED);
        assertThat(jdbc.queryForList("SELECT decision FROM link_scan_result WHERE url_id = ?", String.class, link))
                .containsExactly("ALLOWED");
    }

    // ─── the link changes while it's being scanned ───

    @Test
    void aDestinationChangeMidScan_cancelsTheJob_andLeavesTheLinkUntouched() {
        long link = link("swap");
        jobs.enqueue(link, ScanTrigger.CREATED);
        ClaimedJob job = claimOne();

        // The scan concluded "allowed" about the old destination, but the owner pointed the link elsewhere meanwhile
        JobOutcome outcome = processor(new FakeStage(target -> {
            jdbc.update("UPDATE urls SET long_url = 'https://evil.example/', destination_version = 2 WHERE id = ?", link);
            return allowed();
        })).process(job);

        assertThat(outcome).isEqualTo(JobOutcome.DESTINATION_CHANGED);
        assertThat(urlRow(link)).containsEntry("security_state", "LEGACY").containsEntry("security_version", 0L);
        assertThat(jobRow(link)).containsEntry("state", "CANCELLED").containsEntry("failure_code", "DESTINATION_CHANGED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_scan_result", Integer.class)).isZero();
    }

    @Test
    void aLinkDeletedMidScan_discardsTheResult() {
        long link = link("gone");
        jobs.enqueue(link, ScanTrigger.CREATED);

        JobOutcome outcome = processor(new FakeStage(target -> {
            jdbc.update("DELETE FROM urls WHERE id = ?", link); // as the owner's delete, or 576cfcc's, does
            return allowed();
        })).process(claimOne());

        assertThat(outcome).isEqualTo(JobOutcome.LEASE_LOST);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_scan_job", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_scan_result", Integer.class)).isZero();
    }

    @Test
    void aLinkThatExpiresMidScan_cancelsTheJob() {
        long link = link("expiring");
        jobs.enqueue(link, ScanTrigger.CREATED);

        JobOutcome outcome = processor(new FakeStage(target -> {
            // expiry_time holds UTC wall time (ADR 0027), as Hibernate writes it
            jdbc.update("UPDATE urls SET expiry_time = (now() AT TIME ZONE 'UTC') - interval '1 minute' WHERE id = ?", link);
            return allowed();
        })).process(claimOne());

        assertThat(outcome).isEqualTo(JobOutcome.LINK_EXPIRED);
        assertThat(urlRow(link)).containsEntry("security_state", "LEGACY");
        assertThat(jobRow(link)).containsEntry("state", "CANCELLED").containsEntry("failure_code", "LINK_EXPIRED");
    }

    @Test
    void aLinkThatExpiresLater_isPublished_whateverTheSessionTimeZone() {
        long link = link("later");
        jdbc.update("UPDATE urls SET expiry_time = (now() AT TIME ZONE 'UTC') + interval '1 hour' WHERE id = ?", link);
        assertThat(jdbc.queryForObject("SHOW TIME ZONE", String.class)).as("the test's premise").isEqualTo("Pacific/Kiritimati");
        jobs.enqueue(link, ScanTrigger.CREATED);

        assertThat(processor(new FakeStage(target -> allowed())).process(claimOne())).isEqualTo(JobOutcome.PUBLISHED);
    }

    // ─── failures ───

    @Test
    void failures_areRetriedWithBackoff_thenFail_andNeverAllow() {
        long link = link("flaky");
        jdbc.update("UPDATE urls SET security_state = 'PENDING' WHERE id = ?", link); // a new link, never assessed
        jobs.enqueue(link, ScanTrigger.CREATED);
        FakeStage down = new FakeStage(target -> {
            throw new ScanFailedException("PROVIDER_DOWN", "provider unavailable for " + target.url());
        });
        ScanJobProcessor processor = processor(down);

        assertThat(processor.process(claimOne())).isEqualTo(JobOutcome.RETRY_SCHEDULED);
        assertThat(jobRow(link)).containsEntry("state", "QUEUED").containsEntry("failure_code", "PROVIDER_DOWN")
                .containsEntry("lease_token", null);
        assertThat(jdbc.queryForObject("SELECT run_after > now() + interval '10 seconds' FROM link_scan_job",
                Boolean.class)).as("backed off").isTrue();
        assertThat(jobs.claim(5, LEASE)).as("not due yet").isEmpty();

        makeDue();
        assertThat(processor.process(claimOne())).isEqualTo(JobOutcome.RETRY_SCHEDULED);
        makeDue();
        assertThat(processor.process(claimOne())).isEqualTo(JobOutcome.FAILED);

        assertThat(down.calls()).isEqualTo(3);
        assertThat(jobRow(link)).containsEntry("state", "FAILED").containsEntry("attempts", 3)
                .containsEntry("failure_code", "PROVIDER_DOWN");
        assertThat(urlRow(link)).containsEntry("security_state", "UNKNOWN").containsEntry("security_version", 1L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_scan_result", Integer.class)).isZero();
    }

    @Test
    void aFailedJob_keepsAVerdictThatStillHolds_andDowngradesOneThatDoesnt() {
        long blocked = link("f-blocked");
        long fresh = link("f-fresh");
        long stale = link("f-stale");
        jdbc.update("UPDATE urls SET security_state = 'BLOCKED', status = 'FLAGGED', security_version = 2 WHERE id = ?", blocked);
        jdbc.update("UPDATE urls SET security_state = 'ALLOWED', security_version = 2, "
                + "verdict_valid_until = now() + interval '1 hour' WHERE id = ?", fresh);
        jdbc.update("UPDATE urls SET security_state = 'ALLOWED', security_version = 2, "
                + "verdict_valid_until = now() - interval '1 hour' WHERE id = ?", stale);
        ScanJobRepository oneShot = new ScanJobRepository(jdbc, new DataSourceTransactionManager(pool), 1);
        ScanJobProcessor processor = new ScanJobProcessor(oneShot, new FakeStage(target -> {
            throw new IllegalStateException("down");
        }), backoff(), metrics);
        for (long link : List.of(blocked, fresh, stale)) {
            oneShot.enqueue(link, ScanTrigger.SCHEDULED);
        }

        oneShot.claim(3, LEASE).forEach(job -> assertThat(processor.process(job)).isEqualTo(JobOutcome.FAILED));

        assertThat(urlRow(blocked)).containsEntry("security_state", "BLOCKED").containsEntry("status", "FLAGGED")
                .containsEntry("security_version", 2L);
        assertThat(urlRow(fresh)).containsEntry("security_state", "ALLOWED").containsEntry("security_version", 2L);
        assertThat(urlRow(stale)).containsEntry("security_state", "UNKNOWN").containsEntry("security_version", 3L)
                .containsEntry("verdict_valid_until", null);
        assertThat(jobRow(stale)).containsEntry("failure_code", "IllegalStateException");
    }

    @Test
    void aWorkerThatDiesOnTheLastAttempt_failsTheJob_withoutAnotherRun() {
        long link = link("last");
        jdbc.update("UPDATE urls SET security_state = 'PENDING' WHERE id = ?", link); // a new link, never assessed
        jobs.enqueue(link, ScanTrigger.CREATED);
        jdbc.update("UPDATE link_scan_job SET attempts = 3"); // two failed runs and one that died mid-scan
        jdbc.update("UPDATE link_scan_job SET state = 'RUNNING', lease_token = gen_random_uuid(), "
                + "lease_until = now() - interval '1 second'");
        FakeStage stage = new FakeStage(target -> allowed());

        assertThat(processor(stage).process(claimOne())).isEqualTo(JobOutcome.FAILED);

        assertThat(stage.calls()).isZero();
        assertThat(jobRow(link)).containsEntry("state", "FAILED").containsEntry("failure_code", "LEASE_EXPIRED");
        assertThat(urlRow(link)).containsEntry("security_state", "UNKNOWN");
    }

    @Test
    void oversizedEvidence_isRejectedBeforeAnythingIsWritten() {
        long link = link("big");
        jobs.enqueue(link, ScanTrigger.CREATED);
        ScanVerdict huge = new ScanVerdict(SecurityState.ALLOWED, "test", null, List.of(),
                Map.of("page", "x".repeat(20_000)), false, "fake", Instant.now(), Duration.ofHours(1));

        assertThat(processor(new FakeStage(target -> huge)).process(claimOne())).isEqualTo(JobOutcome.RETRY_SCHEDULED);
        assertThat(jobRow(link)).containsEntry("failure_code", "INVALID_VERDICT");
        assertThat(urlRow(link)).containsEntry("security_state", "LEGACY");
    }

    // ─── the 2-connection pool ───

    @Test
    void noConnectionIsHeld_whileStagesRun_onATwoConnectionPool() throws Exception {
        HikariDataSource twoConnections = ownPool();
        for (int i = 0; i < 4; i++) {
            jobs.enqueue(link("slow" + i), ScanTrigger.CREATED);
        }
        CountDownLatch release = new CountDownLatch(1);
        FakeStage slow = new FakeStage(target -> allowed()).gatedBy(release);
        ScanWorker worker = worker(slow, 4, Duration.ofHours(1), twoConnections);

        assertThat(worker.pollOnce()).isEqualTo(4);
        slow.awaitEntered(4); // four scans in progress, on a pool of two

        assertThat(twoConnections.getHikariPoolMXBean().getActiveConnections()).isZero();
        assertThat(new JdbcTemplate(twoConnections).queryForObject("SELECT 1", Integer.class))
                .as("the app can still use the database").isEqualTo(1);

        release.countDown();
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM link_scan_job WHERE state = 'SUCCEEDED'", Integer.class) == 4);
        await().atMost(Duration.ofSeconds(5)).until(() -> worker.freeSlots() == 4);
    }

    // ─── the schema itself ───

    @Test
    void deletingALink_removesItsJobsAndResults() {
        long link = link("cascade");
        jobs.enqueue(link, ScanTrigger.CREATED);
        processor(new FakeStage(target -> allowed())).process(claimOne());

        jdbc.update("DELETE FROM urls WHERE short_id = 'cascade'");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_scan_job", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_scan_result", Integer.class)).isZero();
    }

    @Test
    void theSchema_refusesARunningJobWithoutALease_andOversizedEvidence() {
        long link = link("schema");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO link_scan_job (url_id, destination_version, trigger, state) "
                + "VALUES (?, 1, 'CREATED', 'RUNNING')", link)).isInstanceOf(DataIntegrityViolationException.class);
        jobs.enqueue(link, ScanTrigger.CREATED);
        long job = jdbc.queryForObject("SELECT id FROM link_scan_job", Long.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO link_scan_result (job_id, url_id, destination_version, "
                + "policy_version, decision, evidence, observed_at) VALUES (?, ?, 1, 'x', 'ALLOWED', "
                + "jsonb_build_object('page', repeat('x', 17000)), now())", job, link))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ─── helpers ───

    private static HikariDataSource newPool(int size) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(POSTGRES.getJdbcUrl());
        config.setUsername(POSTGRES.getUsername());
        config.setPassword(POSTGRES.getPassword());
        config.setMaximumPoolSize(size);
        config.setConnectionTimeout(2_000);
        config.setConnectionInitSql("SET TIME ZONE 'Pacific/Kiritimati'"); // UTC+14
        return new HikariDataSource(config);
    }

    private HikariDataSource ownPool() {
        HikariDataSource own = newPool(2);
        extraPools.add(own);
        return own;
    }

    private ScanWorker worker(ScanStage stage, int concurrency, Duration pollDelay, HikariDataSource on) {
        var repository = on == pool ? jobs
                : new ScanJobRepository(new JdbcTemplate(on), new DataSourceTransactionManager(on), 3);
        ScanWorker worker = new ScanWorker(repository, new ScanJobProcessor(repository, stage, backoff(), metrics),
                concurrency, LEASE, pollDelay, Duration.ofSeconds(1), metrics);
        workers.add(worker);
        return worker;
    }

    private ScanJobProcessor processor(ScanStage stage) {
        return new ScanJobProcessor(jobs, stage, backoff(), metrics);
    }

    private static RetryBackoff backoff() {
        return new RetryBackoff(Duration.ofSeconds(30), Duration.ofMinutes(10));
    }

    private ClaimedJob claimOne() {
        List<ClaimedJob> claimed = jobs.claim(1, LEASE);
        assertThat(claimed).hasSize(1);
        return claimed.getFirst();
    }

    private static long link(String shortId) {
        return jdbc.queryForObject("INSERT INTO urls (short_id, long_url, is_custom, created_at) "
                + "VALUES (?, ?, TRUE, now()) RETURNING id", Long.class, shortId, "https://example.com/" + shortId);
    }

    private static void expireLeases() {
        jdbc.update("UPDATE link_scan_job SET lease_until = now() - interval '1 second' WHERE state = 'RUNNING'");
    }

    private static void makeDue() {
        jdbc.update("UPDATE link_scan_job SET run_after = now() WHERE state = 'QUEUED'");
    }

    private static Map<String, Object> urlRow(long id) {
        return jdbc.queryForMap("SELECT status, security_state, security_version, last_assessed_at, "
                + "verdict_valid_until FROM urls WHERE id = ?", id);
    }

    private static Map<String, Object> jobRow(long urlId) {
        return jdbc.queryForMap("SELECT state, attempts, lease_token, lease_until, failure_code FROM link_scan_job "
                + "WHERE url_id = ? ORDER BY id DESC LIMIT 1", urlId);
    }

    private static int jobCount(long urlId) {
        return jdbc.queryForObject("SELECT count(*) FROM link_scan_job WHERE url_id = ?", Integer.class, urlId);
    }

    private double count(String name, String outcome) {
        var counter = metrics.find(name).tag("outcome", outcome).counter();
        return counter == null ? 0 : counter.count();
    }

    private static ScanVerdict allowed() {
        return new ScanVerdict(SecurityState.ALLOWED, "test", "LOW", List.of("FAKE_CLEAN"), Map.of("fake", true),
                false, "fake", Instant.now(), Duration.ofHours(24));
    }

    private static ScanVerdict verdict(SecurityState decision) {
        return new ScanVerdict(decision, "test", "HIGH", List.of("FAKE"), Map.of(), false, "fake",
                OffsetDateTime.now().toInstant(), null);
    }

    /** The fake scanner: no network, a given answer, and optionally a gate that holds it mid-scan. */
    private static final class FakeStage implements ScanStage {
        private final Function<Target, ScanVerdict> answer;
        private final AtomicInteger calls = new AtomicInteger();
        private final AtomicInteger entered = new AtomicInteger();
        private CountDownLatch gate;

        FakeStage(Function<Target, ScanVerdict> answer) {
            this.answer = answer;
        }

        FakeStage gatedBy(CountDownLatch gate) {
            this.gate = gate;
            return this;
        }

        @Override
        public ScanVerdict scan(Target target) {
            calls.incrementAndGet();
            entered.incrementAndGet();
            if (gate != null) {
                try {
                    if (!gate.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("gate never opened");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
            return answer.apply(target);
        }

        int calls() {
            return calls.get();
        }

        void awaitEntered(int n) {
            await().atMost(Duration.ofSeconds(10)).until(() -> entered.get() >= n);
        }
    }
}
