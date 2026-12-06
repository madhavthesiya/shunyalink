package com.shunyalink.auth;

import com.shunyalink.BaseIntegrationTest;
import com.shunyalink.url.UrlService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The privacy page promises to delete an account "and everything in it" on request (plan PR 15). The owner does that by
 * running docs/operations/delete-account.sql; this test runs that file as it is, so the runbook can't drift from the
 * schema. "Everything" is checked against every table that has a url_id, user_id or operator_id column, so a table added
 * later is covered without editing this test.
 */
class AccountDeletionIntegrationTest extends BaseIntegrationTest {

    private static final Path SCRIPT = Path.of("../docs/operations/delete-account.sql");
    private static final String PLACEHOLDER = "'someone@example.com'";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UrlService urls;

    private long leaving;
    private long staying;

    @BeforeEach
    void accounts() {
        removeTestData();
        leaving = user("leaving@delete.example");
        staying = user("staying@delete.example");
        jdbc.update("UPDATE users SET profile_picture_url = 'https://res.cloudinary.com/x/leaving.webp' WHERE id = ?", leaving);
        urls.shortenUrl("https://leaving.example/one", "it-del-one", null, leaving, "One", null, false, java.util.Set.of("work"));
        urls.shortenUrl("https://leaving.example/two", "it-del-two", null, leaving, "Two", null, false, null);
        urls.shortenUrl("https://staying.example/page", "it-del-stay", null, staying, "Stay", null, false, null);
        runScanJobs(); // checks and their results, for every link

        jdbc.update("INSERT INTO verification_tokens (token, user_id, expires_at) VALUES ('it-del-verify', ?, now())", leaving);
        jdbc.update("INSERT INTO password_reset_tokens (token, user_id, expires_at) VALUES ('it-del-reset', ?, now())", leaving);
        jdbc.update("INSERT INTO analytics_hourly (url_id, bucket_start, human_clicks) VALUES (?, date_trunc('hour', now()), 3)", id("it-del-one"));
        jdbc.update("INSERT INTO link_report (url_id, reason) VALUES (?, 'SPAM')", id("it-del-two"));
        decision(id("it-del-one"), staying);  // about the leaving account's link: goes with the link
        decision(id("it-del-stay"), leaving); // made by the leaving account, about someone else's link: stays, unsigned
    }

    @AfterEach
    void removeTestData() {
        jdbc.update("DELETE FROM urls WHERE short_id LIKE 'it-del%'");
        jdbc.update("DELETE FROM users WHERE email LIKE '%@delete.example'");
    }

    @Test
    void deletingOnlyTheUser_isRefusedWhileItOwnsLinks_whichIsWhyTheScriptDeletesTheLinksFirst() {
        assertThatThrownBy(() -> jdbc.update("DELETE FROM users WHERE id = ?", leaving))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theScript_removesTheAccountAndEverythingItOwns_andNothingElse() throws IOException {
        List<Long> links = List.of(id("it-del-one"), id("it-del-two"));

        Map<String, Object> result = run(" Leaving@Delete.example "); // as it might be pasted from an email

        assertThat(result).containsEntry("accounts_deleted", 1L).containsEntry("links_deleted", 2L)
                .containsEntry("picture_to_delete_in_cloudinary", "https://res.cloudinary.com/x/leaving.webp");
        assertThat(rowsReferring("url_id", links)).as("rows about the account's links, by table").isEmpty();
        assertThat(rowsReferring("user_id", List.of(leaving))).as("rows about the account, by table").isEmpty();
        assertThat(rowsReferring("operator_id", List.of(leaving))).as("decisions signed by the account").isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Long.class, leaving)).isZero();

        // Someone else's link, and the record of why it was decided, stay.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM urls WHERE short_id = 'it-del-stay'", Long.class)).isOne();
        assertThat(jdbc.queryForMap("SELECT operator_id, reason FROM link_review_decision WHERE url_id = ?", id("it-del-stay")))
                .containsEntry("operator_id", null).containsEntry("reason", "Checked by hand");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Long.class, staying)).isOne();
    }

    @Test
    void anAddressWithNoAccount_deletesNothing_andSaysSo() throws IOException {
        long linksBefore = jdbc.queryForObject("SELECT count(*) FROM urls", Long.class);
        long usersBefore = jdbc.queryForObject("SELECT count(*) FROM users", Long.class);

        Map<String, Object> result = run("nobody@delete.example");

        assertThat(result).containsEntry("accounts_deleted", 0L).containsEntry("links_deleted", 0L)
                .containsEntry("picture_to_delete_in_cloudinary", null);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM urls", Long.class)).isEqualTo(linksBefore);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isEqualTo(usersBefore);
    }

    /** The runbook's file with the address put in its one place, as the owner would. */
    private Map<String, Object> run(String email) throws IOException {
        String script = Files.readString(SCRIPT);
        assertThat(script.split(PLACEHOLDER, -1)).as("the address goes in exactly one place").hasSize(2);
        return jdbc.queryForMap(script.replace(PLACEHOLDER, "'" + email.replace("'", "''") + "'"));
    }

    /** "table: n" for every table in the schema with rows whose column holds one of the ids. */
    private List<String> rowsReferring(String column, List<Long> ids) {
        List<String> tables = jdbc.queryForList("""
                SELECT table_name FROM information_schema.columns
                WHERE table_schema = current_schema() AND column_name = ?""", String.class, column);
        assertThat(tables).as("tables with a " + column + " column").isNotEmpty();
        String in = String.join(",", ids.stream().map(String::valueOf).toList());
        return tables.stream()
                .map(table -> table + ": " + jdbc.queryForObject(
                        "SELECT count(*) FROM " + table + " WHERE " + column + " IN (" + in + ")", Long.class))
                .filter(count -> !count.endsWith(": 0"))
                .toList();
    }

    private void decision(long urlId, long operatorId) {
        jdbc.update("""
                INSERT INTO link_review_decision (url_id, operator_id, decision, from_state, reason, security_version, destination_version)
                VALUES (?, ?, 'ALLOW', 'REVIEW', 'Checked by hand', 1, 1)""", urlId, operatorId);
    }

    private long user(String email) {
        return jdbc.queryForObject("INSERT INTO users (email, name) VALUES (?, 'D') RETURNING id", Long.class, email);
    }

    private long id(String shortId) {
        return jdbc.queryForObject("SELECT id FROM urls WHERE short_id = ?", Long.class, shortId);
    }
}
