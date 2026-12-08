package com.shunyalink;

import com.shunyalink.url.MetadataService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base for tests that run the whole application against real PostgreSQL and Redis (Docker required).
 *
 * <p>Containers follow the Testcontainers "singleton" pattern: started once per JVM and shared by every
 * subclass. Per-class {@code @Container} fields would be stopped after the first class while Spring's
 * cached application context kept pointing at them. Ryuk removes the containers when the JVM exits.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate // Spring Boot 4 no longer adds a TestRestTemplate to every @SpringBootTest
@ActiveProfiles("test")
public abstract class BaseIntegrationTest {

    @ServiceConnection
    protected static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @ServiceConnection(name = "redis")
    @SuppressWarnings("resource") // closed by Ryuk at JVM exit (singleton pattern)
    protected static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7.2-alpine")).withExposedPorts(6379);

    static {
        POSTGRES.start();
        REDIS.start();
    }

    /** Link previews fetch third-party pages; that network dependency is not what these tests prove. */
    @MockitoBean
    protected MetadataService metadataService;

    /** The phishing check calls third-party AI providers; by default the mock answers "not phishing". */
    @MockitoBean
    protected com.shunyalink.cp.LlmIntegrationService llmIntegrationService;

    /** Google Safe Browsing is a third-party API too; by default the mock lists nothing (no verdict is "not listed"). */
    @MockitoBean
    protected com.shunyalink.safety.SafeBrowsingClient safeBrowsing;

    /** Following a link's redirects visits third-party sites; by default the mock can't tell where they lead. */
    @MockitoBean
    protected com.shunyalink.url.SafeUrlFetcher urlFetcher;

    @Autowired
    private com.shunyalink.safety.job.ScanJobRepository scanJobs;

    @Autowired
    private com.shunyalink.safety.job.ScanJobProcessor scanJobProcessor;

    /**
     * Does the scan worker's job, synchronously, until nothing is due. The worker itself doesn't run in tests
     * (scheduling is off), so a test decides exactly when queued checks happen. Jobs other tests queued may run too;
     * the mocked AI gives no verdict unless a test says otherwise, so those just back off. Returns how many ran.
     */
    protected int runScanJobs() {
        int ran = 0;
        for (int round = 0; round < 100; round++) {
            var due = scanJobs.claim(20, java.time.Duration.ofMinutes(2));
            if (due.isEmpty()) {
                return ran;
            }
            due.forEach(scanJobProcessor::process);
            ran += due.size();
        }
        throw new IllegalStateException("The scan queue never drained");
    }

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private com.shunyalink.cache.RedisGuard redisGuard;

    /**
     * Safe Browsing's mock lists nothing unless a test says otherwise. It used to return null, which the old check
     * read as "not listed"; policy v1 rightly reads no answer as "unavailable" (plan PR 5), so the default is explicit.
     */
    @BeforeEach
    void safeBrowsingListsNothing() {
        org.mockito.Mockito.when(safeBrowsing.check(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(com.shunyalink.safety.SafeBrowsingClient.Verdict.CLEAR);
    }

    /**
     * Rate-limit buckets, caches and breaker state must not leak between tests, or results depend on order.
     *
     * <p>ASYNC: the keys are gone at once and Redis frees the memory in the background, so the command returns quickly.
     * A plain FLUSHALL once took 1.02 s on a CI runner, past the 1 s command timeout, and failed an unrelated test. A
     * timeout still gets one more try.
     */
    @BeforeEach
    void flushRedis() {
        redisGuard.reset();
        try {
            flushAll();
        } catch (org.springframework.dao.QueryTimeoutException slowRunner) {
            flushAll();
        }
    }

    private void flushAll() {
        stringRedisTemplate.execute((RedisCallback<Void>) connection -> {
            connection.serverCommands().flushAll(org.springframework.data.redis.connection.RedisServerCommands.FlushOption.ASYNC);
            return null;
        });
    }
}
