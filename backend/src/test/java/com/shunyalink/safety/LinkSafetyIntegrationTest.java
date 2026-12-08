package com.shunyalink.safety;

import com.shunyalink.BaseIntegrationTest;
import com.shunyalink.safety.SafeBrowsingClient.Verdict;
import com.shunyalink.url.LinkStatus;
import com.shunyalink.url.ShortenRequest;
import com.shunyalink.url.UrlRepository;
import com.shunyalink.url.UrlService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Roadmap 3.4c, against real PostgreSQL and Redis: Safe Browsing decides before a link exists; the slower AI check runs
 * after it exists, and a link it flags is blocked everywhere its destination could escape.
 */
@AutoConfigureMockMvc
class LinkSafetyIntegrationTest extends BaseIntegrationTest {

    @Autowired private MockMvc http;
    @Autowired private UrlRepository links;
    @Autowired private UrlService urls;
    @Autowired private StringRedisTemplate redis;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private LinkSafetyReview review;

    private java.util.Map<String, Object> securityOf(String shortId) {
        return jdbc.queryForMap("SELECT status, security_state, security_version FROM urls WHERE short_id = ?", shortId);
    }

    @Test
    void flaggingALink_blocksIt_inBothStatusAndSecurityState_atomically() throws Exception {
        String alias = "it-block-" + suffix;
        shorten("https://example.com/turns-bad-" + suffix, alias, null).andExpect(status().isOk());
        assertThat(securityOf(alias)).as("policy v1 at creation: nothing adverse, so it works at once")
                .containsEntry("security_state", "ALLOWED").containsEntry("security_version", 0L);

        assertThat(review.flag(alias, "https://example.com/turns-bad-" + suffix, "safe_browsing")).isTrue();

        assertThat(securityOf(alias)).containsEntry("status", "FLAGGED").containsEntry("security_state", "BLOCKED")
                .containsEntry("security_version", 1L);
        assertThat(review.flag(alias, "https://example.com/turns-bad-" + suffix, "safe_browsing"))
                .as("a repeated verdict changes nothing").isFalse();
        assertThat(securityOf(alias)).containsEntry("security_version", 1L);
    }

    @Test
    void aLinkFlaggedByTheRollbackBuild_isFullyBlocked_byTheNextVerdict() throws Exception {
        // 576cfcc flags with status alone; after a roll-forward the security state must catch up
        String alias = "it-rolled-" + suffix;
        shorten("https://example.com/rolled-" + suffix, alias, null).andExpect(status().isOk());
        jdbc.update("UPDATE urls SET status = 'FLAGGED' WHERE short_id = ?", alias);

        assertThat(review.flag(alias, "https://example.com/rolled-" + suffix, "safe_browsing")).isTrue();
        assertThat(securityOf(alias)).containsEntry("security_state", "BLOCKED").containsEntry("security_version", 1L);
    }

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    /**
     * Gap 1 (threat T11): the AI check used to be a task on an in-memory pool, so a restart between creating a link and
     * checking it lost the check for good. Now the check is a row, committed with the link itself.
     */
    @Test
    void aNewLinksFirstCheck_isCommittedWithTheLink_soARestartCannotLoseIt() throws Exception {
        String alias = "it-durable-" + suffix;
        shorten("https://example.com/durable-" + suffix, alias, null).andExpect(status().isOk());

        assertThat(jdbc.queryForList("SELECT j.trigger || ':' || j.state FROM link_scan_job j "
                + "JOIN urls u ON u.id = j.url_id WHERE u.short_id = ?", String.class, alias))
                .containsExactly("CREATED:QUEUED");
    }

    /**
     * Policy v1 (plan PR 5): a lookalike of a well-known brand is held for review the moment it's created, by a rule
     * that needs no AI, and the verdict says which rule fired and on what evidence. Before, every link waited for the
     * AI, and nothing recorded why a link was judged the way it was.
     */
    @Test
    void aBrandLookalike_isHeldForReviewAtCreation_byANamedRule_withoutWaitingForTheAi() throws Exception {
        String alias = "it-look-" + suffix;
        shorten("https://paypa1-secure.com/login/" + suffix, alias, null).andExpect(status().isOk());

        assertThat(securityOf(alias)).as("decided synchronously, at creation").containsEntry("security_state", "REVIEW");

        runScanJobs(); // the AI gives no verdict here (the mock's default): the deterministic rules still decide
        Map<String, Object> result = jdbc.queryForMap("SELECT r.decision, r.policy_version, r.reason_codes::text AS reasons, "
                + "r.evidence->>'rule' AS rule FROM link_scan_result r JOIN urls u ON u.id = r.url_id WHERE u.short_id = ?", alias);
        assertThat(result).containsEntry("decision", "REVIEW").containsEntry("policy_version", "1")
                .containsEntry("rule", "STRONG_SIGNAL");
        assertThat((String) result.get("reasons")).contains("BRAND_LOOKALIKE");
    }

    @Test
    void shortening_doesNotWaitForTheAiCheck() throws Exception {
        String url = "https://slow-ai.example/" + suffix;
        when(llmIntegrationService.phishingVerdict(url)).thenAnswer(call -> {
            Thread.sleep(3_000); // the AI providers take seconds
            return java.util.Optional.of(false);
        });

        // Warm the shorten path first: when this test runs first in a fresh JVM, the first request also pays for
        // JIT and first-query costs (8.8 s measured on a loaded machine, on unchanged code), which is not what this
        // test is about. It asserts the request doesn't wait for the 3 s AI check.
        shorten("https://warm-up.example/" + suffix, null, null).andExpect(status().isOk());

        long started = System.nanoTime();
        shorten(url, null, null).andExpect(status().isOk());

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(1_500));
    }

    @Test
    void aUrlOnGooglesLists_isRejectedAtOnce_andNothingIsStored() throws Exception {
        String url = "http://malware.testing.google.test/testing/malware/" + suffix;
        when(safeBrowsing.check(url)).thenReturn(Verdict.UNSAFE);

        shorten(url, "it-sb-" + suffix, null).andExpect(status().isBadRequest());

        assertThat(links.findByShortId("it-sb-" + suffix)).isEmpty();
        verify(llmIntegrationService, never()).phishingVerdict(url); // certain already: no AI call is spent
        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_scan_job j JOIN urls u ON u.id = j.url_id "
                + "WHERE u.long_url = ?", Integer.class, url)).isZero();
    }

    /** LinkGuard's case: a link that was fine when it was made, and that Google lists by the time the check runs. */
    @Test
    void aLinkListedAfterItWasMade_worksUntilTheVerdict_thenIsBlocked_evenWhereItWasCached() throws Exception {
        String url = "https://paypa1-login.example.com/login/" + suffix;
        String alias = "it-listed-" + suffix;

        // Created at once (not listed yet); it redirects, and the redirect is cached as ACTIVE
        shorten(url, alias, null).andExpect(status().isOk());
        http.perform(get("/" + alias)).andExpect(status().isFound()).andExpect(header().string("Location", url));
        assertThat(redis.<String, String>opsForHash().get("url:entity:" + alias, "status")).isEqualTo("ACTIVE");

        // Google lists it; the worker runs the queued check: the verdict is published, and the cached copy is dropped
        when(safeBrowsing.check(url)).thenReturn(Verdict.UNSAFE);
        runScanJobs();
        assertThat(links.findByShortId(alias).orElseThrow().getStatus()).isEqualTo(LinkStatus.FLAGGED);
        assertThat(securityOf(alias)).containsEntry("security_state", "BLOCKED").containsEntry("security_version", 1L);
        assertThat(redis.hasKey("url:entity:" + alias)).isFalse();
        assertThat(jdbc.queryForObject("SELECT reason_codes::text FROM link_scan_result r JOIN urls u ON u.id = r.url_id "
                + "WHERE u.short_id = ?", String.class, alias)).startsWith("[\"SAFE_BROWSING_MATCH\"");

        // The cached ACTIVE copy is gone: visitors get the warning page, never the destination
        http.perform(get("/" + alias))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", endsWith("/blocked/" + alias)));
        // The block is cached too (checked at once: the delayed second eviction may drop this entry later, harmlessly)
        assertThat(redis.<String, String>opsForHash().get("url:entity:" + alias, "status")).isEqualTo("FLAGGED");
        // ...and a link-preview bot gets the warning as well (the User-Agent is client-controlled)
        String preview = http.perform(get("/" + alias).header("User-Agent", "facebookexternalhit/1.1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(preview).contains("Blocked link").doesNotContain("paypa1-login");
    }

    /** ADR 0061: a model's opinion alone holds a link for a person to look at; it never blocks, and visitors still pass. */
    @Test
    void aLinkTheAiFlags_isHeldForReview_andStillRedirects() throws Exception {
        String url = "https://paypa1-login.example.com/login/ai-" + suffix; // "login": a shape signal, so the AI is asked
        String alias = "it-ai-" + suffix;
        when(llmIntegrationService.phishingVerdict(url)).thenReturn(java.util.Optional.of(true));
        shorten(url, alias, null).andExpect(status().isOk());

        runScanJobs();

        assertThat(securityOf(alias)).containsEntry("security_state", "REVIEW").containsEntry("status", "ACTIVE");
        assertThat(jdbc.queryForObject("SELECT reason_codes::text FROM link_scan_result r JOIN urls u ON u.id = r.url_id "
                + "WHERE u.short_id = ?", String.class, alias)).isEqualTo("[\"AI_FLAGGED\", \"AI_PHISHING\"]");
        http.perform(get("/" + alias)).andExpect(status().isFound()).andExpect(header().string("Location", url));
    }

    @Test
    void aLinkTheAiClears_isAllowedForADay_andKeepsRedirecting() throws Exception {
        String url = "https://example.com/clean-" + suffix;
        String alias = "it-clean-" + suffix;
        when(llmIntegrationService.phishingVerdict(url)).thenReturn(java.util.Optional.of(false));
        shorten(url, alias, null).andExpect(status().isOk());

        runScanJobs();

        assertThat(securityOf(alias)).containsEntry("status", "ACTIVE").containsEntry("security_state", "ALLOWED")
                .containsEntry("security_version", 1L);
        assertThat(jdbc.queryForObject("SELECT verdict_valid_until > now() + interval '23 hours' FROM urls "
                + "WHERE short_id = ?", Boolean.class, alias)).isTrue();
        http.perform(get("/" + alias)).andExpect(status().isFound()).andExpect(header().string("Location", url));
    }

    /**
     * Policy v1 makes the AI advisory (plan PR 5). In PR 4 it was the only evidence, so an outage ended UNKNOWN. Now
     * Safe Browsing and the URL's shape are evidence too: an AI outage doesn't stop a verdict they support, and the
     * gap is recorded on the result (AI_UNAVAILABLE) instead of being retried three times.
     */
    @Test
    void anAiOutage_isRecorded_butTheOtherEvidenceStillDecides() throws Exception {
        String url = "https://example.com/login/outage-" + suffix; // "login" under a real domain ending is a URL-shape signal: the AI is asked only about links with one (ADR 0060)
        String alias = "it-outage-" + suffix;
        when(llmIntegrationService.phishingVerdict(url)).thenReturn(java.util.Optional.empty());
        shorten(url, alias, null).andExpect(status().isOk());

        runScanJobs();

        verify(llmIntegrationService, org.mockito.Mockito.times(1)).phishingVerdict(url);
        assertThat(securityOf(alias)).containsEntry("security_state", "ALLOWED").containsEntry("security_version", 1L);
        assertThat(jdbc.queryForObject("SELECT reason_codes::text FROM link_scan_result r JOIN urls u ON u.id = r.url_id "
                + "WHERE u.short_id = ?", String.class, alias)).contains("AI_UNAVAILABLE");
    }

    /**
     * As shipped, the AI is asked only about links with a URL-shape signal (ADR 0060): asked about every link, it
     * flagged 44% of ordinary sites in the evaluation, and while LinkGuard observes, its flag blocks.
     */
    @Test
    void aLinkWithNoShapeSignal_neverReachesTheAi() throws Exception {
        String url = "https://example.com/recipes-" + suffix;
        String alias = "it-plain-" + suffix;
        shorten(url, alias, null).andExpect(status().isOk());

        runScanJobs();

        verify(llmIntegrationService, org.mockito.Mockito.never()).phishingVerdict(url);
        assertThat(securityOf(alias)).containsEntry("security_state", "ALLOWED");
    }

    /**
     * Safe Browsing is the authoritative source: without it a link can't be called fine. It's created (an outage must
     * not stop shortening) but starts UNKNOWN, the job retries, and the link stays UNKNOWN, never ALLOWED. Visitors still
     * reach it, as before, until UNKNOWN is enforced (plan PR 6).
     */
    @Test
    void aSafeBrowsingOutage_startsTheLinkUnknown_isRetried_andNeverEndsAllowed() throws Exception {
        String url = "https://example.com/sb-outage-" + suffix;
        String alias = "it-sbout-" + suffix;
        when(safeBrowsing.check(url)).thenReturn(Verdict.UNAVAILABLE);
        when(llmIntegrationService.phishingVerdict(url)).thenReturn(java.util.Optional.of(false));
        shorten(url, alias, null).andExpect(status().isOk());
        assertThat(securityOf(alias)).containsEntry("security_state", "UNKNOWN");

        for (int attempt = 1; attempt <= 3; attempt++) {
            runScanJobs();
            // the backoff is real (15 s or more): move this job's due time instead of waiting for it
            jdbc.update("UPDATE link_scan_job SET run_after = now() WHERE state = 'QUEUED' "
                    + "AND url_id = (SELECT id FROM urls WHERE short_id = ?)", alias);
        }

        assertThat(securityOf(alias)).containsEntry("status", "ACTIVE").containsEntry("security_state", "UNKNOWN");
        assertThat(jdbc.queryForMap("SELECT j.state, j.failure_code FROM link_scan_job j JOIN urls u ON u.id = j.url_id "
                + "WHERE u.short_id = ?", alias)).containsEntry("state", "FAILED")
                .containsEntry("failure_code", "SAFE_BROWSING_UNAVAILABLE");
        verify(llmIntegrationService, never()).phishingVerdict(url); // no AI call is spent while the scan can't finish
        http.perform(get("/" + alias)).andExpect(status().isFound()).andExpect(header().string("Location", url));
    }

    @Test
    void aFlaggedLink_cannotBeUnlockedWithItsPassword_andItsOwnerSeesItAsFlagged() throws Exception {
        String url = "https://paypa1-login.example/locked-" + suffix;
        String alias = "it-lock-" + suffix;
        long owner = jdbc.queryForObject("INSERT INTO users (email, name) VALUES (?, 'Safety test') RETURNING id",
                Long.class, alias + "@safety.example");
        shorten(url, alias, "open-sesame").andExpect(status().isOk());
        jdbc.update("UPDATE urls SET user_id = ? WHERE short_id = ?", owner, alias);
        assertThat(links.block(alias)).isEqualTo(1);
        assertThat(links.block(alias)).as("a repeated verdict changes nothing").isZero();

        String body = http.perform(post("/api/v1/url/resolve/" + alias)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"open-sesame\"}"))
                .andExpect(status().isForbidden())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("paypa1-login");

        assertThat(urls.getMyLinks(owner, null, false, PageRequest.of(0, 10)).getContent())
                .singleElement()
                .satisfies(link -> {
                    assertThat(link.getStatus()).isEqualTo(LinkStatus.FLAGGED);
                    assertThat(link.getSecurityState()).isEqualTo(SecurityState.BLOCKED);
                });
        jdbc.update("DELETE FROM urls WHERE user_id = ?", owner);
        jdbc.update("DELETE FROM users WHERE id = ?", owner);
    }

    private ResultActions shorten(String longUrl, String alias, String password) throws Exception {
        ShortenRequest request = new ShortenRequest();
        request.setLongUrl(longUrl);
        request.setCustomAlias(alias);
        request.setPassword(password);
        return http.perform(post("/api/v1/url/shorten")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(request)));
    }
}
