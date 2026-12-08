package com.shunyalink.safety;

import com.shunyalink.BaseIntegrationTest;
import com.shunyalink.safety.SafeBrowsingClient.Verdict;
import com.shunyalink.security.JwtService;
import com.shunyalink.url.UrlEntity;
import com.shunyalink.url.UrlRepository;
import com.shunyalink.url.UrlService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Plan PR 7: an owner can see what LinkGuard found, and ask for another look. Nobody else can. */
@AutoConfigureMockMvc
class LinkSecurityIntegrationTest extends BaseIntegrationTest {

    private static final String URL = "https://destination.example.com/login"; // "login" under a real domain ending is a URL-shape signal: the AI is asked only about links with one (ADR 0060)
    private static final String SECURITY = "/api/v1/url/it-sec/security";

    @Autowired private MockMvc http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtService tokens;
    @Autowired private UrlService urls;
    @Autowired private LinkSafetyReview review;

    @Autowired private UrlRepository links;
    @Autowired private PlatformTransactionManager transactions;

    private long owner;

    @BeforeEach
    void aLinkWithAnOwner() {
        removeTestData();
        owner = user("owner@sec.example");
        urls.shortenUrl(URL, "it-sec", null, owner, "Mine", null, false, null);
    }

    @AfterEach
    void removeTestData() {
        jdbc.update("DELETE FROM urls WHERE short_id LIKE 'it-sec%'");
        jdbc.update("DELETE FROM users WHERE email LIKE '%@sec.example'");
    }

    @Test
    void theOwnerSeesWhatWasFoundAndWhy_withoutTheEvidenceItself() throws Exception {
        as(owner, get(SECURITY)).andExpect(status().isOk())
                .andExpect(jsonPath("$.checking").value(true)).andExpect(jsonPath("$.checks", hasSize(0)));

        when(llmIntegrationService.phishingVerdict(URL)).thenReturn(Optional.of(true));
        runScanJobs();

        String body = as(owner, get(SECURITY)).andExpect(jsonPath("$.state").value("BLOCKED"))
                .andExpect(jsonPath("$.checking").value(false))
                .andExpect(jsonPath("$.checks[0].result").value("BLOCKED"))
                .andExpect(jsonPath("$.checks[0].checkedAt").isNotEmpty()).andExpect(jsonPath("$.lastCheckedAt").isNotEmpty())
                .andExpect(jsonPath("$.checks[0].reasons", hasItem("AI_FLAGGED")))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("destination.example", "cites", "evidence");
    }

    @Test
    void aBlockByTheDailyRecheck_leavesItsReason() throws Exception {
        runScanJobs();
        review.flag("it-sec", URL, "safe_browsing");

        as(owner, get(SECURITY)).andExpect(jsonPath("$.state").value("BLOCKED"))
                .andExpect(jsonPath("$.checks[0].result").value("BLOCKED"))
                .andExpect(jsonPath("$.checks[0].reasons", hasItem("SAFE_BROWSING_MATCH")));
    }

    @Test
    void aCheckThatCouldNotFinish_isShownAsUnfinished_notAsAFinding() throws Exception {
        when(safeBrowsing.check(URL)).thenReturn(Verdict.UNAVAILABLE);
        for (int attempt = 0; attempt < 3; attempt++) {
            jdbc.update("UPDATE link_scan_job SET run_after = now() WHERE state = 'QUEUED'");
            runScanJobs();
        }
        as(owner, get(SECURITY)).andExpect(jsonPath("$.checking").value(false))
                .andExpect(jsonPath("$.checks[0].result").value("UNKNOWN"))
                .andExpect(jsonPath("$.checks[0].reasons", hasSize(0)));
    }

    @Test
    void anyoneElse_getsTheSameAnswerAsForALinkThatDoesNotExist() throws Exception {
        long stranger = user("stranger@sec.example");
        as(stranger, get(SECURITY)).andExpect(status().isNotFound());
        as(stranger, post(SECURITY + "/recheck")).andExpect(status().isNotFound());
        as(owner, get("/api/v1/url/it-sec-none/security")).andExpect(status().isNotFound());
        http.perform(get(SECURITY)).andExpect(status().isUnauthorized());
        http.perform(post(SECURITY + "/recheck")).andExpect(status().isUnauthorized());
    }

    @Test
    void askingAgainWhileACheckRuns_changesNothing_andFiveChecksADayAreEnough() throws Exception {
        for (int i = 0; i < 10; i++) { // the link's first check is still waiting: these don't count
            as(owner, post(SECURITY + "/recheck")).andExpect(status().isOk()).andExpect(jsonPath("$.checking").value(true));
        }
        assertThat(jobs()).isEqualTo(1);

        for (int check = 1; check <= 5; check++) {
            runScanJobs();
            as(owner, post(SECURITY + "/recheck")).andExpect(status().isOk()).andExpect(jsonPath("$.checking").value(true));
            assertThat(jobs()).isEqualTo(1 + check);
        }
        runScanJobs();
        as(owner, post(SECURITY + "/recheck")).andExpect(status().isTooManyRequests());
        assertThat(jobs()).isEqualTo(6);
    }

    @Test
    void theListCanShowOnlyBlockedLinks() throws Exception {
        urls.shortenUrl("https://destination.example/other", "it-sec-ok", null, owner, "Fine", null, false, null);
        review.flag("it-sec", URL, "safe_browsing");

        as(owner, get("/api/v1/url/my-links?blocked=true")).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].shortId").value("it-sec"));
        as(owner, get("/api/v1/url/my-links?blocked=true&search=fine")).andExpect(jsonPath("$.totalElements").value(0));
        as(owner, get("/api/v1/url/my-links")).andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void theSummaryCountsEveryLinkOfTheOwner_byState_andNobodyElses() throws Exception {
        urls.shortenUrl("https://destination.example/fine", "it-sec-fine", null, owner, "Fine", null, false, null);
        urls.shortenUrl("https://destination.example/wait", "it-sec-wait", null, owner, "Waiting", null, false, null);
        urls.shortenUrl("https://destination.example/old", "it-sec-old", null, owner, "Old", null, false, null);
        urls.shortenUrl("https://destination.example/theirs", "it-sec-theirs", null, user("other@sec.example"), "Theirs", null, false, null);
        review.flag("it-sec", URL, "safe_browsing");
        jdbc.update("UPDATE urls SET security_state = 'ALLOWED', last_assessed_at = TIMESTAMPTZ '2026-12-06 07:00:00+00' WHERE short_id IN ('it-sec-fine', 'it-sec-theirs')");
        jdbc.update("UPDATE urls SET security_state = 'PENDING' WHERE short_id = 'it-sec-wait'");
        jdbc.update("UPDATE urls SET security_state = 'LEGACY', last_assessed_at = NULL WHERE short_id = 'it-sec-old'");

        as(owner, get("/api/v1/url/my-links/summary")).andExpect(status().isOk())
                .andExpect(jsonPath("$.fine").value(1)).andExpect(jsonPath("$.checking").value(1))
                .andExpect(jsonPath("$.blocked").value(1)).andExpect(jsonPath("$.unchecked").value(1))
                .andExpect(jsonPath("$.review").value(0)).andExpect(jsonPath("$.delayed").value(0))
                .andExpect(jsonPath("$.oldestFineCheck").value("2026-12-06T07:00:00Z"));
    }

    @Test
    void theSummaryNeedsASignedInOwner() throws Exception {
        http.perform(get("/api/v1/url/my-links/summary")).andExpect(status().isUnauthorized());
    }

    /** An edit loads the link, and saves it a moment later. A block that lands in between must survive the save. */
    @Test
    void editingALink_whileItIsBeingBlocked_doesNotUnblockIt() {
        new TransactionTemplate(transactions).executeWithoutResult(edit -> {
            UrlEntity link = links.findByShortId("it-sec").orElseThrow();
            CompletableFuture.runAsync(() -> review.flag("it-sec", URL, "safe_browsing")).join(); // another transaction
            link.setTitle("A new title");
        });
        assertThat(jdbc.queryForMap("SELECT title, status, security_state, security_version FROM urls WHERE short_id = 'it-sec'"))
                .containsEntry("title", "A new title").containsEntry("status", "FLAGGED")
                .containsEntry("security_state", "BLOCKED").containsEntry("security_version", 1L);
    }

    private int jobs() {
        return jdbc.queryForObject("SELECT count(*) FROM link_scan_job j JOIN urls u ON u.id = j.url_id WHERE u.short_id = 'it-sec'", Integer.class);
    }

    private long user(String email) {
        return jdbc.queryForObject("INSERT INTO users (email, name) VALUES (?, 'S') RETURNING id", Long.class, email);
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return http.perform(request.header("Authorization", "Bearer " + tokens.generateToken(userId, userId + "@sec.example")));
    }
}
