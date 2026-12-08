package com.shunyalink.usage;

import com.shunyalink.BaseIntegrationTest;
import com.shunyalink.security.JwtService;
import com.shunyalink.usage.UsageNumbers.Usage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The real-users phase's numbers (plan PR 15) against real PostgreSQL. Other tests share the database, so each check is a
 * difference: read, add known rows, read again.
 */
@AutoConfigureMockMvc
class UsageIntegrationTest extends BaseIntegrationTest {

    @Autowired private UsageNumbers numbers;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc http;
    @Autowired private JwtService tokens;

    @BeforeEach
    @AfterEach
    void removeTestData() {
        jdbc.update("DELETE FROM urls WHERE short_id LIKE 'it-use%'");
        jdbc.update("DELETE FROM users WHERE email LIKE '%@usage.example'");
    }

    @Test
    void countsOtherPeoplesAccountsLinksVisitsChecksAndReports_butNotTheOperatorsOwn() {
        Usage before = numbers.now();

        long friend = user("friend@usage.example", "USER", "now()", true);
        user("old@usage.example", "USER", "now() - interval '30 days'", false);
        long operator = user("operator@usage.example", "ADMIN", "now()", true);
        long fresh = link("it-use-1", friend, "now()", 5, "now()", "ALLOWED");
        link("it-use-2", friend, "now() - interval '20 days'", 7, "now() - interval '10 days'", "BLOCKED");
        long anonymous = link("it-use-3", null, "now()", 1, null, "REVIEW");
        long mine = link("it-use-4", operator, "now()", 100, "now()", "ALLOWED");
        scan(fresh, true);
        scan(anonymous, false);
        scan(mine, true);
        report(anonymous, "now()");
        report(mine, "now()");

        Usage after = numbers.now();

        assertThat(after.people().signUps() - before.people().signUps()).isEqualTo(2);
        assertThat(after.people().signUpsLast7Days() - before.people().signUpsLast7Days()).isEqualTo(1);
        assertThat(after.people().verified() - before.people().verified()).isEqualTo(1);
        assertThat(after.links().links() - before.links().links()).isEqualTo(3);
        assertThat(after.links().madeLast7Days() - before.links().madeLast7Days()).isEqualTo(2);
        assertThat(after.links().madeWithoutAccount() - before.links().madeWithoutAccount()).isEqualTo(1);
        assertThat(after.links().creatorsLast7Days() - before.links().creatorsLast7Days()).isEqualTo(1);
        assertThat(after.links().visitedLast7Days() - before.links().visitedLast7Days()).isEqualTo(1);
        assertThat(after.links().visits() - before.links().visits()).isEqualTo(13); // 5 + 7 + 1; the operator's 100 left out
        assertThat(after.linkGuard().linksByState().getOrDefault("REVIEW", 0L)
                - before.linkGuard().linksByState().getOrDefault("REVIEW", 0L)).isEqualTo(1);
        assertThat(after.linkGuard().linksByState().getOrDefault("BLOCKED", 0L)
                - before.linkGuard().linksByState().getOrDefault("BLOCKED", 0L)).isEqualTo(1);
        assertThat(after.linkGuard().checksLast7Days() - before.linkGuard().checksLast7Days()).isEqualTo(2);
        assertThat(after.linkGuard().checksThatAskedAiLast7Days() - before.linkGuard().checksThatAskedAiLast7Days()).isEqualTo(1);
        assertThat(after.reports().reports() - before.reports().reports()).isEqualTo(1);
        assertThat(after.reports().reportsLast7Days() - before.reports().reportsLast7Days()).isEqualTo(1);
    }

    @Test
    void onlyAnOperatorCanReadThem_toAnyoneElseTheyDontExist() throws Exception {
        long friend = user("friend@usage.example", "USER", "now()", true);
        long operator = user("operator@usage.example", "ADMIN", "now()", true);

        http.perform(get("/api/v1/admin/usage")).andExpect(status().isUnauthorized());
        http.perform(get("/api/v1/admin/usage").header("Authorization", "Bearer " + tokens.generateToken(friend, "friend@usage.example")))
                .andExpect(status().isNotFound());
        http.perform(get("/api/v1/admin/usage").header("Authorization", "Bearer " + tokens.generateToken(operator, "operator@usage.example")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.people.signUps").isNumber())
                .andExpect(jsonPath("$.links.visits").isNumber())
                .andExpect(jsonPath("$.readAt").isString());
    }

    private long user(String email, String role, String createdAt, boolean verified) {
        return jdbc.queryForObject("INSERT INTO users (email, name, role, email_verified, created_at) VALUES (?, 'U', ?, ?, "
                + "(" + createdAt + ") AT TIME ZONE 'UTC') RETURNING id", Long.class, email, role, verified);
    }

    private long link(String shortId, Long owner, String createdAt, long clicks, String visitedAt, String state) {
        return jdbc.queryForObject("INSERT INTO urls (short_id, long_url, user_id, created_at, click_count, last_accessed_time, "
                        + "security_state, status) VALUES (?, ?, ?, (" + createdAt + ") AT TIME ZONE 'UTC', ?, "
                        + (visitedAt == null ? "NULL" : "(" + visitedAt + ") AT TIME ZONE 'UTC'") + ", ?, ?) RETURNING id",
                Long.class, shortId, "https://usage.example/" + shortId, owner, clicks, state,
                state.equals("BLOCKED") ? "FLAGGED" : "ACTIVE"); // the database keeps the two in step
    }

    private void scan(long urlId, boolean aiUsed) {
        long job = jdbc.queryForObject("INSERT INTO link_scan_job (url_id, destination_version, trigger, state) "
                + "VALUES (?, 1, 'CREATED', 'SUCCEEDED') RETURNING id", Long.class, urlId);
        jdbc.update("INSERT INTO link_scan_result (job_id, url_id, destination_version, policy_version, decision, ai_used, "
                + "observed_at) VALUES (?, ?, 1, '1', 'ALLOWED', ?, now())", job, urlId, aiUsed);
    }

    private void report(long urlId, String at) {
        jdbc.update("INSERT INTO link_report (url_id, reason, created_at) VALUES (?, 'SPAM', " + at + ")", urlId);
    }
}
