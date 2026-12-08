package com.shunyalink;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Release check 9 (plan PR 12): PostgreSQL is the source of truth, so losing it can't be hidden. It mustn't take down
 * what can still work, though. Links people already use keep redirecting with their last known answer, and a blocked
 * one stays blocked. Anything that needs the database says so quickly, instead of hanging or answering 500. The health
 * check tells a person the database is down without telling the host to restart a server that is fine. And everything
 * comes back by itself.
 *
 * <p>Pausing the container makes every query hang until the driver's socket timeout (5 s): the worst way to fail,
 * worse than a refused connection, which fails at once.
 *
 * <p>The outage changes the application, not only the database: the redirect back-off stays armed for 15 s and the pool
 * holds broken connections. Other test classes share this Spring context, so it is thrown away afterwards. Without
 * that, a test of stale cached links that ran within 15 s saw them, correctly, not re-checked, and failed (CI, 8 Dec).
 */
@DirtiesContext
@AutoConfigureMockMvc
class DatabaseOutageIntegrationTest extends BaseIntegrationTest {

    private static final String FINE = "https://example.com/still-fine";

    @Autowired private MockMvc http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StringRedisTemplate redis;

    /** How long each request took while the database was down, for docs/linkguard/failures.md. */
    private final Map<String, Long> millis = new LinkedHashMap<>();

    @BeforeEach
    void twoLinksPeopleUse() throws Exception {
        jdbc.update("INSERT INTO urls (short_id, long_url, is_custom, click_count, show_on_bio, created_at, status, security_state) "
                + "VALUES ('it-db-fine', ?, true, 0, false, now(), 'ACTIVE', 'ALLOWED'), "
                + "('it-db-bad', 'https://example.com/turned-bad', true, 0, false, now(), 'FLAGGED', 'BLOCKED')", FINE);
        http.perform(get("/it-db-fine"));
        http.perform(get("/it-db-bad"));
        for (String shortId : new String[] {"it-db-fine", "it-db-bad"}) {
            // Older than the minute a cached link is trusted, so a redirect asks PostgreSQL first, as most would by then
            redis.opsForHash().put("url:entity:" + shortId, "readAt", String.valueOf(System.currentTimeMillis() - 120_000));
        }
    }

    @AfterEach
    void cleanUp() {
        resume();
        await().atMost(Duration.ofSeconds(30)).ignoreExceptions()
                .until(() -> jdbc.update("DELETE FROM urls WHERE short_id LIKE 'it-db-%'") >= 0);
    }

    @Test
    void whileItIsDown_linksPeopleUseKeepWorking_theRestFailsFastAndSaysSo_andItAllComesBackByItself() throws Exception {
        pause();

        MockHttpServletResponse fine = timed("cached link, first visit", get("/it-db-fine"));
        assertThat(fine.getStatus()).isEqualTo(302);
        assertThat(fine.getHeader("Location")).isEqualTo(FINE);
        for (int visit = 2; visit <= 8; visit++) { // a few seconds of visits: past the driver's timeout, and a 5 s refresh claim
            assertThat(timed("cached link, visit " + visit, get("/it-db-fine")).getHeader("Location")).isEqualTo(FINE);
            Thread.sleep(500);
        }
        assertThat(millis.entrySet()).filteredOn(e -> e.getKey().startsWith("cached link, visit"))
                .as("only the first visit waits to find the database gone: one that asked it again would take at least the 2 s "
                        + "connect timeout; below that is this machine's noise").allSatisfy(e -> assertThat(e.getValue()).isLessThan(1_500));
        assertThat(timed("blocked link", get("/it-db-bad")).getHeader("Location")).endsWith("/blocked/it-db-bad");

        MockHttpServletResponse unknown = timed("link not in the cache", get("/it-db-unknown"));
        assertThat(unknown.getStatus()).isEqualTo(503);
        assertThat(unknown.getHeader("Retry-After")).isNotBlank();
        assertThat(unknown.getContentAsString()).contains("Try again in a minute");
        MockHttpServletResponse shorten = timed("shorten", post("/api/v1/url/shorten").contentType(MediaType.APPLICATION_JSON)
                .content("{\"longUrl\":\"https://example.com/new\"}"));
        assertThat(shorten.getStatus()).isEqualTo(503);
        assertThat(millis.get("link not in the cache")).as("fails within the driver's timeouts, never hangs").isLessThan(10_000);
        assertThat(millis.get("shorten")).isLessThan(10_000);

        assertThat(timed("health", get("/actuator/health")).getStatus()).as("so the uptime monitor emails the owner").isEqualTo(503);
        assertThat(timed("liveness", get("/actuator/health/liveness")).getStatus())
                .as("so Render keeps the server that still serves cached links, instead of restarting it").isEqualTo(200);
        System.out.println("DATABASE-OUTAGE timings (ms): " + millis);

        resume();
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofSeconds(1))
                .until(() -> http.perform(get("/it-db-unknown")).andReturn().getResponse().getStatus() == 404);
        assertThat(http.perform(get("/actuator/health")).andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(http.perform(get("/it-db-fine")).andReturn().getResponse().getHeader("Location")).isEqualTo(FINE);
    }

    private MockHttpServletResponse timed(String what, RequestBuilder request) throws Exception {
        long start = System.nanoTime();
        MockHttpServletResponse response = http.perform(request).andReturn().getResponse();
        millis.put(what, (System.nanoTime() - start) / 1_000_000);
        return response;
    }

    private static void pause() {
        POSTGRES.getDockerClient().pauseContainerCmd(POSTGRES.getContainerId()).exec();
    }

    private static void resume() {
        try {
            POSTGRES.getDockerClient().unpauseContainerCmd(POSTGRES.getContainerId()).exec();
        } catch (RuntimeException notPaused) {
            // already running
        }
    }
}
