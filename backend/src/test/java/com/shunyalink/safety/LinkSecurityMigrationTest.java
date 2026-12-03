package com.shunyalink.safety;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V20 (LinkGuard plan PR 2, ADR 0033) against real PostgreSQL 17, the version production runs. The schema is
 * migrated to V19, filled the way production holds it today, then migrated to the latest version. The SQL statements
 * marked "576cfcc" are the ones the rollback build issues; they must keep working on the new schema.
 */
class LinkSecurityMigrationTest {

    @SuppressWarnings("resource") // stopped in @AfterAll
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
    private static JdbcTemplate jdbc;

    @BeforeAll
    static void migrateAcrossV20() {
        POSTGRES.start();
        var dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);

        flyway(dataSource, MigrationVersion.fromVersion("19")).migrate();
        // Production today: an ordinary link, and one a safety check flagged (3.4c)
        jdbc.update("INSERT INTO urls (short_id, long_url, is_custom, created_at) VALUES ('ok', 'https://example.com/ok', TRUE, now())");
        jdbc.update("INSERT INTO urls (short_id, long_url, is_custom, created_at, status) VALUES ('bad', 'https://example.com/bad', TRUE, now(), 'FLAGGED')");

        flyway(dataSource, MigrationVersion.LATEST).migrate();
    }

    private static Flyway flyway(DriverManagerDataSource dataSource, MigrationVersion target) {
        return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target(target).load();
    }

    @AfterAll
    static void stop() {
        POSTGRES.stop();
    }

    private static Map<String, Object> security(String shortId) {
        return jdbc.queryForMap("SELECT status, security_state, security_version, destination_version, "
                + "last_assessed_at, verdict_valid_until, next_scan_at FROM urls WHERE short_id = ?", shortId);
    }

    @Test
    void aLinkFlaggedBeforeTheMigration_isBlocked_atVersion1() {
        assertThat(security("bad")).containsEntry("status", "FLAGGED").containsEntry("security_state", "BLOCKED")
                .containsEntry("security_version", 1L).containsEntry("destination_version", 1);
    }

    @Test
    void anActiveLinkBeforeTheMigration_isLegacy_notYetAssessed() {
        assertThat(security("ok")).containsEntry("status", "ACTIVE").containsEntry("security_state", "LEGACY")
                .containsEntry("security_version", 0L).containsEntry("last_assessed_at", null)
                .containsEntry("verdict_valid_until", null);
        assertThat(security("ok").get("next_scan_at")).as("V22: every link has a time for its next check").isNotNull();
    }

    @Test
    void the576cfccInsert_withoutTheNewColumns_getsSafeDefaults() {
        jdbc.update("INSERT INTO urls (short_id, long_url, is_custom, created_at) VALUES ('old-build', 'https://example.com/o', TRUE, now())");
        assertThat(security("old-build")).containsEntry("security_state", "LEGACY")
                .containsEntry("security_version", 0L).containsEntry("destination_version", 1);
        assertThat(security("old-build").get("next_scan_at")).isNotNull();
    }

    @Test
    void the576cfccFlagStatement_stillWorks_soARollbackCanStillBlock() {
        jdbc.update("INSERT INTO urls (short_id, long_url, is_custom, created_at) VALUES ('rolled-back', 'https://example.com/r', TRUE, now())");
        // UrlRepository.flagIfActive as 576cfcc issues it: status only
        int flagged = jdbc.update("UPDATE urls SET status = 'FLAGGED' WHERE short_id = 'rolled-back' AND status = 'ACTIVE'");
        assertThat(flagged).isEqualTo(1);
        assertThat(security("rolled-back")).containsEntry("status", "FLAGGED");
    }

    @Test
    void blockedWithoutFlaggedStatus_isRefusedByTheDatabase() {
        // The rollback rule (plan §3.6): 576cfcc only reads status, so a BLOCKED link must always be FLAGGED there
        jdbc.update("INSERT INTO urls (short_id, long_url, is_custom, created_at) VALUES ('half', 'https://example.com/h', TRUE, now())");
        assertThatThrownBy(() -> jdbc.update("UPDATE urls SET security_state = 'BLOCKED' WHERE short_id = 'half'"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("urls_blocked_is_flagged");
    }

    @Test
    void anUnknownSecurityState_isRefusedByTheDatabase() {
        assertThatThrownBy(() -> jdbc.update("UPDATE urls SET security_state = 'MAYBE' WHERE short_id = 'ok'"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("urls_security_state_check");
    }
}
