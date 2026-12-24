package com.shunyalink.safety.job;

import com.shunyalink.safety.LinkSecurity;
import com.shunyalink.safety.SecurityState;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The scan queue (ADR 0031): a PostgreSQL table, claimed with {@code FOR UPDATE SKIP LOCKED} and leased.
 *
 * <p>A job goes claim → work → publish. Claim and publish are each one short transaction; the work between them
 * holds no transaction and no connection, because provider calls take seconds and the pool has 2 connections.
 *
 * <p>Publishing (or rescheduling) is fenced three ways, in one transaction:
 * <ol>
 *   <li><b>The lease token.</b> A worker whose lease expired, and whose job another worker has since claimed, holds
 *       a token that no longer matches. It writes nothing. This is what makes execution at-least-once but
 *       publication at-most-once, however many replicas run.</li>
 *   <li><b>The destination version.</b> A result about a destination the link no longer points to is cancelled.</li>
 *   <li><b>The link itself.</b> A deleted link took its jobs with it (cascade); an expired one is cancelled.</li>
 * </ol>
 *
 * <p>Every time decision uses the database clock ({@code now()}), so replicas with skewed clocks agree on leases.
 */
public class ScanJobRepository {

    // Checked here before writing. V21's limits (16 KB, 2 KB) are a backstop with headroom: PostgreSQL prints jsonb
    // with spaces after ':' and ',', so its text is longer than Jackson's compact output.
    static final int MAX_EVIDENCE_BYTES = 12_288;
    static final int MAX_REASON_CODE_BYTES = 1_024;
    private static final int MAX_FAILURE_CODE = 64;
    private static final JsonMapper JSON = JsonMapper.shared();

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final int maxAttempts;

    public ScanJobRepository(JdbcTemplate jdbc, PlatformTransactionManager transactions, int maxAttempts) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("A job needs at least one attempt");
        }
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setTimeout(5); // a publish is a handful of row writes; anything longer is a stuck lock
        this.maxAttempts = maxAttempts;
    }

    public int maxAttempts() {
        return maxAttempts;
    }

    /**
     * Queues a scan of the link's current destination. Returns false, and changes nothing, if a job for that
     * destination is already queued or running (the partial unique index), or if the link doesn't exist.
     * Joins the caller's transaction when there is one, so a link and its first scan can commit together (plan PR 4).
     */
    public boolean enqueue(long urlId, ScanTrigger trigger) {
        return jdbc.update("""
                INSERT INTO link_scan_job (url_id, destination_version, trigger)
                SELECT id, destination_version, ? FROM urls WHERE id = ?
                ON CONFLICT (url_id, destination_version) WHERE state IN ('QUEUED', 'RUNNING') DO NOTHING
                """, trigger.name(), urlId) == 1;
    }

    /** {@link #enqueue(long, ScanTrigger)}, for a caller that knows the link by its address. */
    public boolean enqueue(String shortId, ScanTrigger trigger) {
        return jdbc.query("SELECT id FROM urls WHERE short_id = ?", (rs, row) -> rs.getLong(1), shortId).stream()
                .anyMatch(id -> enqueue(id, trigger));
    }

    /**
     * A link's safety as its owner sees it; empty if this user has no such link. The state and "is a check running" come from
     * one statement: read separately, a check finishing in between would look like a finished check with the old state, and
     * a page that then stops asking would keep it.
     */
    public Optional<LinkSecurity> securityOf(String shortId, long ownerId) {
        return jdbc.query("""
                SELECT u.id, u.security_state, u.last_assessed_at,
                       EXISTS (SELECT 1 FROM link_scan_job j WHERE j.url_id = u.id AND j.state IN ('QUEUED', 'RUNNING')) AS checking
                  FROM urls u WHERE u.short_id = ? AND u.user_id = ?
                """, (rs, row) -> new LinkSecurity(SecurityState.valueOf(rs.getString("security_state")),
                        rs.getBoolean("checking"), instant(rs.getObject("last_assessed_at", OffsetDateTime.class)),
                        recentChecks(rs.getLong("id"))), shortId, ownerId).stream().findFirst();
    }

    private List<LinkSecurity.Check> recentChecks(long urlId) {
        return jdbc.query("""
                SELECT j.finished_at, COALESCE(r.decision, 'UNKNOWN') AS result, COALESCE(r.reason_codes, '[]') AS reasons
                  FROM link_scan_job j LEFT JOIN link_scan_result r ON r.job_id = j.id
                 WHERE j.url_id = ? AND j.state IN ('SUCCEEDED', 'FAILED')
                 ORDER BY j.finished_at DESC, j.id DESC LIMIT 20
                """, (rs, row) -> new LinkSecurity.Check(rs.getObject("finished_at", OffsetDateTime.class).toInstant(),
                        SecurityState.valueOf(rs.getString("result")),
                        List.of(JSON.readValue(rs.getString("reasons"), String[].class))), urlId);
    }

    /**
     * Claims up to {@code limit} jobs: due queued ones, and running ones whose lease has expired (their worker died).
     * Each gets a fresh lease token, and its attempt count goes up by one. Rows another worker is claiming at the
     * same moment are skipped, not waited for. One statement, so one short transaction.
     */
    public List<ClaimedJob> claim(int limit, Duration lease) {
        if (limit <= 0) {
            return List.of();
        }
        if (lease.compareTo(Duration.ofSeconds(1)) < 0) {
            throw new IllegalArgumentException("A lease shorter than a second would expire mid-claim");
        }
        return jdbc.query("""
                WITH claimed AS (
                    UPDATE link_scan_job j
                       SET state = 'RUNNING', lease_token = gen_random_uuid(),
                           lease_until = now() + make_interval(secs => ?::double precision),
                           attempts = j.attempts + 1, updated_at = now()
                     WHERE j.id IN (SELECT id FROM link_scan_job
                                     WHERE (state = 'QUEUED' AND run_after <= now())
                                        OR (state = 'RUNNING' AND lease_until <= now())
                                     ORDER BY run_after, id
                                     LIMIT ?
                                       FOR UPDATE SKIP LOCKED)
                 RETURNING j.id, j.url_id, j.destination_version, j.trigger, j.attempts, j.lease_token)
                SELECT c.*, u.short_id, u.long_url FROM claimed c JOIN urls u ON u.id = c.url_id ORDER BY c.id
                """, CLAIMED, seconds(lease), limit);
    }

    /**
     * Applies a verdict, if this worker still owns the job and the link still points where it did. Writes the
     * result (once: {@code job_id} is unique), moves the link's security state with a compare-and-set on its
     * version, and finishes the job, all in one transaction.
     *
     * <p>A scan never lifts a block: on a BLOCKED link the result is recorded but the state stays. Unblocking is an
     * explicit operator decision (plan PR 10). A BLOCKED verdict is mirrored as {@code status = FLAGGED}, so the
     * rollback build still blocks the link (plan §3.6).
     *
     * @throws IllegalArgumentException before anything is written, if the evidence or reason codes are too large
     */
    public JobOutcome publish(ClaimedJob job, ScanVerdict verdict) {
        String reasonCodes = json(verdict.reasonCodes(), MAX_REASON_CODE_BYTES, "Reason codes");
        String evidence = json(verdict.evidence(), MAX_EVIDENCE_BYTES, "Evidence");
        return transaction.execute(status -> {
            Fence fence = fence(job);
            if (fence.stop() != null) {
                return fence.stop();
            }
            LinkRow link = fence.link();
            jdbc.update("""
                    INSERT INTO link_scan_result (job_id, url_id, destination_version, policy_version, decision,
                                                  risk_band, reason_codes, evidence, ai_used, provider, observed_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?)
                    """, job.id(), job.urlId(), job.destinationVersion(), verdict.policyVersion(),
                    verdict.decision().name(), verdict.riskBand(), reasonCodes, evidence, verdict.aiUsed(),
                    verdict.provider(), OffsetDateTime.ofInstant(verdict.observedAt(), ZoneOffset.UTC));

            // A person's allow covers the doubts they looked at (ADR 0050): for the destination they allowed, a check's REVIEW
            // doesn't hold the link again. The result above still records the check's own verdict, and hard evidence (a
            // Safe Browsing listing) still blocks.
            boolean personAllowed = onlyADoubt(verdict) && operatorAllowed(job);
            SecurityState applied = link.state() == SecurityState.BLOCKED ? SecurityState.BLOCKED
                    : personAllowed ? SecurityState.ALLOWED : verdict.decision();
            boolean allowed = applied == SecurityState.ALLOWED;
            java.time.Duration allowedFor = personAllowed ? com.shunyalink.safety.scan.PolicyV1.ALLOWED_FOR : verdict.allowedFor();
            compareAndSet(link, job, """
                    UPDATE urls SET security_state = ?, security_version = security_version + 1,
                           status = CASE WHEN ?::boolean THEN 'FLAGGED' ELSE status END,
                           last_assessed_at = now(),
                           owner_notice_due = CASE WHEN ?::boolean AND security_state <> 'BLOCKED' AND user_id IS NOT NULL
                                                   THEN now() ELSE owner_notice_due END,
                           verdict_valid_until = CASE WHEN ?::boolean
                                                      THEN now() + make_interval(secs => ?::double precision) END
                     WHERE id = ? AND security_version = ?
                    """, applied.name(), applied == SecurityState.BLOCKED, applied == SecurityState.BLOCKED, allowed,
                    allowed ? seconds(allowedFor) : 0.0, job.urlId(), link.securityVersion());
            finish(job, "SUCCEEDED", null);
            return personAllowed && allowed ? JobOutcome.PERSON_ALLOWED : JobOutcome.PUBLISHED;
        });
    }

    /**
     * The stage couldn't conclude. Before the last attempt the job is queued again after {@code retryAfter};
     * after it, the job fails and the link gets the state {@link #afterFailure} gives. Fenced like a publish.
     */
    public JobOutcome retryOrFail(ClaimedJob job, String failureCode, Duration retryAfter) {
        String code = failureCode.length() > MAX_FAILURE_CODE ? failureCode.substring(0, MAX_FAILURE_CODE) : failureCode;
        return transaction.execute(status -> {
            Fence fence = fence(job);
            if (fence.stop() != null) {
                return fence.stop();
            }
            if (job.attempt() < maxAttempts) {
                jdbc.update("""
                        UPDATE link_scan_job
                           SET state = 'QUEUED', run_after = now() + make_interval(secs => ?::double precision),
                               lease_token = NULL, lease_until = NULL, failure_code = ?, updated_at = now()
                         WHERE id = ?
                        """, seconds(retryAfter), code, job.id());
                return JobOutcome.RETRY_SCHEDULED;
            }
            finish(job, "FAILED", code);
            LinkRow link = fence.link();
            SecurityState next = afterFailure(link.state(), link.verdictFresh());
            if (next != link.state()) {
                compareAndSet(link, job, """
                        UPDATE urls SET security_state = ?, security_version = security_version + 1,
                               verdict_valid_until = NULL, next_scan_at = now() + interval '15 minutes'
                         WHERE id = ? AND security_version = ?
                        """, next.name(), job.urlId(), link.securityVersion());
            }
            return JobOutcome.FAILED;
        });
    }

    /**
     * A failure never produces ALLOWED, and never weakens a verdict that still holds (ADR 0031):
     * no verdict yet → UNKNOWN; a fresh ALLOWED stands until it expires; anything restrictive stays. So does LEGACY: it
     * worked before LinkGuard, and an outage during a check says nothing about it.
     */
    static SecurityState afterFailure(SecurityState current, boolean verdictFresh) {
        return switch (current) {
            case PENDING -> SecurityState.UNKNOWN;
            case ALLOWED -> verdictFresh ? SecurityState.ALLOWED : SecurityState.UNKNOWN;
            case LEGACY, REVIEW, BLOCKED, UNKNOWN -> current;
        };
    }

    // ─── the fence ───

    private record LinkRow(int destinationVersion, SecurityState state, long securityVersion, boolean expired,
                           boolean verdictFresh) {
    }

    /** Either a reason to stop, or the locked link to write to. */
    private record Fence(JobOutcome stop, LinkRow link) {
    }

    private Fence fence(ClaimedJob job) {
        // Lock order: the link, then the job. Deleting a link locks in the same order (the row, then its cascade),
        // so the two can't deadlock. NO KEY UPDATE: we never change the id, so enqueues (whose foreign key takes a
        // KEY SHARE lock on the link) aren't blocked by a publish.
        // expiry_time is a plain timestamp holding UTC wall time (ADR 0027), so it's compared with UTC wall time:
        // comparing it with now() directly would shift by the session's time zone.
        List<LinkRow> links = jdbc.query("""
                SELECT destination_version, security_state, security_version,
                       expiry_time IS NOT NULL AND expiry_time <= (now() AT TIME ZONE 'UTC') AS expired,
                       verdict_valid_until IS NOT NULL AND verdict_valid_until > now() AS verdict_fresh
                  FROM urls WHERE id = ? FOR NO KEY UPDATE
                """, (rs, row) -> new LinkRow(rs.getInt("destination_version"),
                        SecurityState.valueOf(rs.getString("security_state")), rs.getLong("security_version"),
                        rs.getBoolean("expired"), rs.getBoolean("verdict_fresh")), job.urlId());
        if (links.isEmpty()) {
            return new Fence(JobOutcome.LEASE_LOST, null); // the link was deleted, and its jobs with it
        }
        List<UUID> tokens = jdbc.query("SELECT lease_token FROM link_scan_job WHERE id = ? AND state = 'RUNNING' FOR UPDATE",
                (rs, row) -> rs.getObject(1, UUID.class), job.id());
        if (tokens.isEmpty() || !job.leaseToken().equals(tokens.getFirst())) {
            return new Fence(JobOutcome.LEASE_LOST, null); // someone else owns it now, or it's finished: hands off
        }
        LinkRow link = links.getFirst();
        if (link.destinationVersion() != job.destinationVersion()) {
            finish(job, "CANCELLED", "DESTINATION_CHANGED");
            return new Fence(JobOutcome.DESTINATION_CHANGED, null);
        }
        if (link.expired()) {
            finish(job, "CANCELLED", "LINK_EXPIRED");
            return new Fence(JobOutcome.LINK_EXPIRED, null);
        }
        return new Fence(null, link);
    }

    /**
     * A verdict a person's allow can overrule: REVIEW, or a block that rests on the AI's flag alone. Policy v1 no longer
     * blocks on that flag (ADR 0061), so the second case only guards against its return: the model is a doubt, not evidence.
     * Without this, a person's allow lasted only until the next check.
     */
    static boolean onlyADoubt(ScanVerdict verdict) {
        return verdict.decision() == SecurityState.REVIEW
                || verdict.decision() == SecurityState.BLOCKED && verdict.reasonCodes().contains("AI_FLAGGED")
                        && !verdict.reasonCodes().contains("SAFE_BROWSING_MATCH");
    }

    /** True if the latest operator decision on this destination of the link was ALLOW. */
    private boolean operatorAllowed(ClaimedJob job) {
        return jdbc.query("""
                SELECT decision = 'ALLOW' FROM link_review_decision WHERE url_id = ? AND destination_version = ?
                 ORDER BY created_at DESC, id DESC LIMIT 1
                """, rs -> rs.next() && rs.getBoolean(1), job.urlId(), job.destinationVersion());
    }

    private void finish(ClaimedJob job, String state, String failureCode) {
        jdbc.update("""
                UPDATE link_scan_job SET state = ?, failure_code = COALESCE(?, failure_code),
                       lease_token = NULL, lease_until = NULL, finished_at = now(), updated_at = now()
                 WHERE id = ?
                """, state, failureCode, job.id());
    }

    /** The link row is locked, so this can't miss; if it ever does, the whole publication rolls back. */
    private void compareAndSet(LinkRow link, ClaimedJob job, String sql, Object... args) {
        if (jdbc.update(sql, args) != 1) {
            throw new IllegalStateException("Link " + job.urlId() + " moved past security version "
                    + link.securityVersion() + " while locked");
        }
    }

    // ─── helpers ───

    private static final RowMapper<ClaimedJob> CLAIMED = (rs, row) -> new ClaimedJob(rs.getLong("id"),
            rs.getLong("url_id"), rs.getString("short_id"), rs.getInt("destination_version"),
            ScanTrigger.valueOf(rs.getString("trigger")),
            rs.getInt("attempts"), rs.getObject("lease_token", UUID.class), rs.getString("long_url"));

    private static Instant instant(OffsetDateTime time) {
        return time == null ? null : time.toInstant();
    }

    private static double seconds(Duration duration) {
        return duration.toMillis() / 1000.0;
    }

    private static String json(Object value, int maxBytes, String what) {
        String text = JSON.writeValueAsString(value);
        if (text.getBytes(StandardCharsets.UTF_8).length > maxBytes) {
            throw new IllegalArgumentException(what + " exceed " + maxBytes + " bytes");
        }
        return text;
    }
}
