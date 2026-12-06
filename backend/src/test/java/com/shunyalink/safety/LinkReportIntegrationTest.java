package com.shunyalink.safety;

import com.shunyalink.BaseIntegrationTest;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Plan PR 10: anyone can report a link. A report asks for a check now; it never blocks a link by itself. */
@AutoConfigureMockMvc
class LinkReportIntegrationTest extends BaseIntegrationTest {

    @Autowired private MockMvc http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UrlService urls;

    @BeforeEach
    void aLink() {
        removeTestData();
        long owner = jdbc.queryForObject("INSERT INTO users (email, name) VALUES ('owner@report.example', 'R') RETURNING id", Long.class);
        urls.shortenUrl("https://destination.example/page", "it-rep", null, owner, "Mine", null, false, null);
        runScanJobs(); // the check every new link gets, so the queue is empty before a report
    }

    @AfterEach
    void removeTestData() {
        jdbc.update("DELETE FROM urls WHERE short_id LIKE 'it-rep%'");
        jdbc.update("DELETE FROM users WHERE email LIKE '%@report.example'");
    }

    @Test
    void aReport_needsNoAccount_isKept_andAsksForACheck_butNeverChangesTheLinksState() throws Exception {
        String before = state();

        report("it-rep", "203.0.113.7", "{\"reason\":\"PHISHING\",\"note\":\"  Asks for my bank password  \"}")
                .andExpect(status().isAccepted());

        assertThat(jdbc.queryForList("SELECT reason, note FROM link_report r JOIN urls u ON u.id = r.url_id WHERE u.short_id = 'it-rep'"))
                .singleElement().satisfies(row -> {
                    assertThat(row.get("reason")).isEqualTo("PHISHING");
                    assertThat(row.get("note")).isEqualTo("Asks for my bank password");
                });
        assertThat(jdbc.queryForList("SELECT j.trigger FROM link_scan_job j JOIN urls u ON u.id = j.url_id"
                + " WHERE u.short_id = 'it-rep' AND j.state = 'QUEUED'", String.class)).containsExactly("REPORT");
        assertThat(state()).isEqualTo(before);
    }

    @Test
    void whoReported_isNeverStored() {
        assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_name = 'link_report'", String.class))
                .containsExactlyInAnyOrder("id", "url_id", "reason", "note", "created_at");
    }

    @Test
    void onePersonReportsALinkOnceADay_soOneAngryVisitorCountsOnce() throws Exception {
        report("it-rep", "203.0.113.7", "{\"reason\":\"SPAM\"}").andExpect(status().isAccepted());
        report("it-rep", "203.0.113.7", "{\"reason\":\"SCAM\"}").andExpect(status().isTooManyRequests());
        report("it-rep", "198.51.100.9", "{\"reason\":\"SCAM\"}").andExpect(status().isAccepted());

        assertThat(reports()).isEqualTo(2);
    }

    @Test
    void anUnknownLink_isNotFound_andNothingIsKept() throws Exception {
        report("it-rep-none", "203.0.113.7", "{\"reason\":\"MALWARE\"}").andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_report", Integer.class)).isZero();
    }

    @Test
    void aReasonOutsideTheList_orALongNote_isRefused() throws Exception {
        report("it-rep", "203.0.113.7", "{\"reason\":\"BORING\"}").andExpect(status().isBadRequest());
        report("it-rep", "203.0.113.8", "{}").andExpect(status().isBadRequest());
        report("it-rep", "203.0.113.9", "{\"reason\":\"OTHER\",\"note\":\"" + "x".repeat(501) + "\"}").andExpect(status().isBadRequest());

        assertThat(reports()).isZero();
    }

    @Test
    void deletingTheLink_deletesItsReports() throws Exception {
        report("it-rep", "203.0.113.7", "{\"reason\":\"OTHER\"}").andExpect(status().isAccepted());
        jdbc.update("DELETE FROM urls WHERE short_id = 'it-rep'");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM link_report", Integer.class)).isZero();
    }

    private ResultActions report(String shortId, String ip, String body) throws Exception {
        return http.perform(post("/api/v1/report/" + shortId).with(request -> {
            request.setRemoteAddr(ip);
            return request;
        }).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int reports() {
        return jdbc.queryForObject("SELECT count(*) FROM link_report r JOIN urls u ON u.id = r.url_id WHERE u.short_id = 'it-rep'", Integer.class);
    }

    private String state() {
        return jdbc.queryForObject("SELECT security_state FROM urls WHERE short_id = 'it-rep'", String.class);
    }
}
