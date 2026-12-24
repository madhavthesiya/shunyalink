package com.shunyalink.safety;

import com.shunyalink.BaseIntegrationTest;
import com.shunyalink.safety.SafeBrowsingClient.Verdict;
import com.shunyalink.safety.job.ScanJobRepository;
import com.shunyalink.safety.job.ScanTrigger;
import com.shunyalink.security.JwtService;
import com.shunyalink.url.UrlService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Plan PR 10 part 3 (ADR 0050): a person looks at what the checks couldn't settle and at what visitors reported, and decides.
 * Every decision is recorded, and none can be made on a view that's out of date.
 */
@AutoConfigureMockMvc
class LinkReviewIntegrationTest extends BaseIntegrationTest {

    private static final String QUEUE = "/api/v1/admin/review";
    private static final String LOOKALIKE = "https://paypa1-secure.com/login/it-rev";

    @Autowired private MockMvc http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtService tokens;
    @Autowired private UrlService urls;
    @Autowired private ScanJobRepository scans;
    @Autowired private io.micrometer.core.instrument.MeterRegistry metrics;

    private long owner;
    private long operator;

    @BeforeEach
    void links() {
        removeTestData();
        owner = user("owner@review.example", "USER");
        operator = user("operator@review.example", "ADMIN");
        urls.shortenUrl("https://fine.example/page", "it-rev-fine", null, owner, "Fine", null, false, null);
        urls.shortenUrl("https://blocked.example/page", "it-rev-blocked", null, owner, "Blocked", null, false, null);
        urls.shortenUrl("https://reported.example/page", "it-rev-reported", null, owner, "Reported", null, false, null);
        urls.shortenUrl(LOOKALIKE, "it-rev-held", null, owner, "Held", null, false, null);
        runScanJobs();
        jdbc.update("UPDATE urls SET security_state = 'ALLOWED' WHERE short_id IN ('it-rev-fine', 'it-rev-reported')");
        jdbc.update("UPDATE urls SET security_state = 'BLOCKED', status = 'FLAGGED' WHERE short_id = 'it-rev-blocked'");
        jdbc.update("INSERT INTO link_report (url_id, reason, note) SELECT id, 'SCAM', 'Promises free recharge' FROM urls WHERE short_id = 'it-rev-reported'");
    }

    @AfterEach
    void removeTestData() {
        jdbc.update("DELETE FROM urls WHERE short_id LIKE 'it-rev%'");
        jdbc.update("DELETE FROM users WHERE email LIKE '%@review.example'");
    }

    @Test
    void onlyAnOperatorSeesTheQueue_toAnyoneElseItDoesntExist() throws Exception {
        as(owner, get(QUEUE)).andExpect(status().isNotFound());
        as(owner, decide("it-rev-held", "ALLOW", "Looks fine to me", version("it-rev-held"))).andExpect(status().isNotFound());
        http.perform(get(QUEUE)).andExpect(status().isUnauthorized());
        assertThat(state("it-rev-held")).isEqualTo("REVIEW");
    }

    @Test
    void theQueue_hasHeldBlockedAndReportedLinks_withWhatTheOperatorNeeds_butNotFineOnes() throws Exception {
        String body = as(operator, get(QUEUE)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].shortId", hasItem("it-rev-held")))
                .andExpect(jsonPath("$[*].shortId", hasItem("it-rev-blocked")))
                .andExpect(jsonPath("$[*].shortId", hasItem("it-rev-reported")))
                .andExpect(jsonPath("$[*].shortId", not(hasItem("it-rev-fine"))))
                .andExpect(jsonPath("$[?(@.shortId == 'it-rev-reported')].reports").value(1))
                .andExpect(jsonPath("$[?(@.shortId == 'it-rev-reported')].reasons[0]").value("SCAM"))
                .andExpect(jsonPath("$[?(@.shortId == 'it-rev-reported')].notes[0]").value("Promises free recharge"))
                .andExpect(jsonPath("$[?(@.shortId == 'it-rev-held')].longUrl").value(LOOKALIKE))
                .andReturn().getResponse().getContentAsString();

        // Held links come first: their owners are waiting. Compared among this test's own links, because held links other
        // tests leave in the shared database may rank ahead of ours (first on main after #102: an it-look-… link).
        java.util.List<String> order = com.jayway.jsonpath.JsonPath.<java.util.List<String>>read(body, "$[*].shortId").stream()
                .filter(id -> id.startsWith("it-rev-")).toList();
        assertThat(order.getFirst()).isEqualTo("it-rev-held");
    }

    @Test
    void allowingABlockedLink_liftsTheBlock_isRecorded_andTakesItOutOfTheQueue() throws Exception {
        long before = version("it-rev-blocked");

        as(operator, decide("it-rev-blocked", "ALLOW", "False positive: the college's own login page", before))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ALLOWED"));

        Map<String, Object> link = jdbc.queryForMap("SELECT security_state, status, security_version FROM urls WHERE short_id = 'it-rev-blocked'");
        assertThat(link).containsEntry("security_state", "ALLOWED").containsEntry("status", "ACTIVE")
                .containsEntry("security_version", before + 1);
        assertThat(jdbc.queryForMap("SELECT d.operator_id, d.decision, d.from_state, d.reason, d.security_version FROM link_review_decision d"
                + " JOIN urls u ON u.id = d.url_id WHERE u.short_id = 'it-rev-blocked'"))
                .containsEntry("operator_id", operator).containsEntry("decision", "ALLOW").containsEntry("from_state", "BLOCKED")
                .containsEntry("reason", "False positive: the college's own login page").containsEntry("security_version", before + 1);
        as(operator, get(QUEUE)).andExpect(jsonPath("$[*].shortId", not(hasItem("it-rev-blocked"))));
    }

    @Test
    void blockingALink_flagsItForTheOldBuildToo_andTellsItsOwner() throws Exception {
        as(operator, decide("it-rev-reported", "BLOCK", "Fake recharge offer, confirmed", version("it-rev-reported")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("BLOCKED"));

        assertThat(jdbc.queryForMap("SELECT security_state, status, owner_notice_due IS NOT NULL AS told FROM urls WHERE short_id = 'it-rev-reported'"))
                .containsEntry("security_state", "BLOCKED").containsEntry("status", "FLAGGED").containsEntry("told", true);
        as(operator, get(QUEUE)).andExpect(jsonPath("$[*].shortId", not(hasItem("it-rev-reported")))); // decided: blocked stays out
    }

    /** A cached link is trusted for a minute (ADR 0038), so a decision has to drop the copy, or visitors see the old answer. */
    @Test
    void aDecisionOnACachedLink_reachesVisitorsAtOnce() throws Exception {
        http.perform(get("/it-rev-reported")).andExpect(header().string("Location", "https://reported.example/page")); // cached now

        as(operator, decide("it-rev-reported", "BLOCK", "Fake recharge offer", version("it-rev-reported"))).andExpect(status().isOk());
        http.perform(get("/it-rev-reported")).andExpect(header().string("Location", endsWith("/blocked/it-rev-reported"))); // cached again

        as(operator, decide("it-rev-reported", "ALLOW", "The owner fixed the page", version("it-rev-reported"))).andExpect(status().isOk());
        http.perform(get("/it-rev-reported")).andExpect(header().string("Location", "https://reported.example/page"));
    }

    @Test
    void aDecisionOnAnOutOfDateView_isRefused_andChangesNothing() throws Exception {
        long seen = version("it-rev-held");
        jdbc.update("UPDATE urls SET security_version = security_version + 1 WHERE short_id = 'it-rev-held'"); // a check finished meanwhile

        as(operator, decide("it-rev-held", "ALLOW", "Looks fine", seen)).andExpect(status().isConflict());

        assertThat(state("it-rev-held")).isEqualTo("REVIEW");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_review_decision", Integer.class)).isZero();
    }

    @Test
    void aDecisionNeedsAReason() throws Exception {
        as(operator, decide("it-rev-held", "ALLOW", "   ", version("it-rev-held"))).andExpect(status().isBadRequest());
        assertThat(state("it-rev-held")).isEqualTo("REVIEW");
    }

    @Test
    void aReportAfterADecision_bringsTheLinkBack() throws Exception {
        as(operator, decide("it-rev-reported", "ALLOW", "Checked: a real offer", version("it-rev-reported"))).andExpect(status().isOk());
        as(operator, get(QUEUE)).andExpect(jsonPath("$[*].shortId", not(hasItem("it-rev-reported"))));

        jdbc.update("INSERT INTO link_report (url_id, reason, created_at) SELECT id, 'PHISHING', now() + interval '1 second' FROM urls WHERE short_id = 'it-rev-reported'");

        as(operator, get(QUEUE)).andExpect(jsonPath("$[*].shortId", hasItem("it-rev-reported")));
    }

    /**
     * A person's allow covers the doubts they looked at: the next check of the same destination raises the same doubt, and
     * mustn't hold the link again. New hard evidence still blocks it.
     */
    @Test
    void afterAnOperatorAllowsAHeldLink_theSameDoubtDoesntHoldItAgain_butAMalwareListingStillBlocksIt() throws Exception {
        as(operator, decide("it-rev-held", "ALLOW", "A real shop, not PayPal", version("it-rev-held"))).andExpect(status().isOk());

        scans.enqueue(id("it-rev-held"), ScanTrigger.SCHEDULED);
        runScanJobs();
        assertThat(state("it-rev-held")).as("the lookalike rule fires again, on what the operator already saw").isEqualTo("ALLOWED");

        when(safeBrowsing.check(LOOKALIKE)).thenReturn(Verdict.UNSAFE);
        scans.enqueue(id("it-rev-held"), ScanTrigger.SCHEDULED);
        runScanJobs();
        assertThat(state("it-rev-held")).isEqualTo("BLOCKED");
    }

    /**
     * An AI flag is a doubt, not hard evidence: it only holds a link for review (ADR 0061). After a person allowed the
     * page, the model saying "phishing" again on a re-check must not even do that, or email its owner.
     */
    @Test
    void afterAnOperatorAllowsALink_anAiFlagOnTheSamePage_doesntBlockItAgain() throws Exception {
        as(operator, decide("it-rev-held", "ALLOW", "A real shop, not PayPal", version("it-rev-held"))).andExpect(status().isOk());
        when(llmIntegrationService.phishingVerdict(org.mockito.ArgumentMatchers.anyString())).thenReturn(java.util.Optional.of(true));
        double flaggedBefore = metrics.counter("shunyalink.links.flagged", "source", "ai").count();
        double overruledBefore = metrics.counter("shunyalink.linkguard.scan.jobs", "outcome", "PERSON_ALLOWED").count();

        scans.enqueue(id("it-rev-held"), ScanTrigger.MANUAL); // the owner's "Check it now"
        runScanJobs();

        assertThat(metrics.counter("shunyalink.links.flagged", "source", "ai").count()).as("not counted as a block").isEqualTo(flaggedBefore);
        assertThat(metrics.counter("shunyalink.linkguard.scan.jobs", "outcome", "PERSON_ALLOWED").count()).isEqualTo(overruledBefore + 1);
        assertThat(jdbc.queryForMap("SELECT security_state, status, owner_notice_due IS NOT NULL AS told FROM urls WHERE short_id = 'it-rev-held'"))
                .containsEntry("security_state", "ALLOWED").containsEntry("status", "ACTIVE").containsEntry("told", false);
        assertThat(jdbc.queryForObject("SELECT r.decision FROM link_scan_result r JOIN urls u ON u.id = r.url_id"
                + " WHERE u.short_id = 'it-rev-held' ORDER BY r.id DESC LIMIT 1", String.class))
                .as("the check's own verdict is still recorded as it was").isEqualTo("REVIEW");
    }

    /** The allow was for the page the operator looked at. Pointed somewhere else, the link is judged afresh. */
    @Test
    void anOperatorsAllow_doesntCoverANewDestination() throws Exception {
        as(operator, decide("it-rev-held", "ALLOW", "A real shop, not PayPal", version("it-rev-held"))).andExpect(status().isOk());
        jdbc.update("UPDATE urls SET long_url = 'https://paypa1-secure.com/other', destination_version = destination_version + 1"
                + " WHERE short_id = 'it-rev-held'");

        scans.enqueue(id("it-rev-held"), ScanTrigger.SCHEDULED);
        runScanJobs();

        assertThat(state("it-rev-held")).isEqualTo("REVIEW");
    }

    private MockHttpServletRequestBuilder decide(String shortId, String decision, String reason, long securityVersion) {
        return post(QUEUE + "/" + shortId).contentType(MediaType.APPLICATION_JSON).content("""
                {"decision":"%s","reason":"%s","securityVersion":%d}""".formatted(decision, reason, securityVersion));
    }

    private long user(String email, String role) {
        return jdbc.queryForObject("INSERT INTO users (email, name, role) VALUES (?, 'R', ?) RETURNING id", Long.class, email, role);
    }

    private long version(String shortId) {
        return jdbc.queryForObject("SELECT security_version FROM urls WHERE short_id = ?", Long.class, shortId);
    }

    private long id(String shortId) {
        return jdbc.queryForObject("SELECT id FROM urls WHERE short_id = ?", Long.class, shortId);
    }

    private String state(String shortId) {
        return jdbc.queryForObject("SELECT security_state FROM urls WHERE short_id = ?", String.class, shortId);
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return http.perform(request.header("Authorization", "Bearer " + tokens.generateToken(userId, userId + "@review.example")));
    }
}
