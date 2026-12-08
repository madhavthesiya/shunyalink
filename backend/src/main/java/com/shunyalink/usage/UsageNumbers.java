package com.shunyalink.usage;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How much ShunyaLink is used, for the real-users phase (plan PR 15): totals and the last 7 days, nothing about any one
 * person. Operators' own accounts and links are left out, so the numbers are other people's. Visits come from each
 * link's counter (synced from Redis every 30 s); there's no per-day history of them, so visits per week come from
 * comparing two readings.
 *
 * <p>{@code users.created_at} and {@code urls} times are {@code timestamp} columns written in UTC, so they're compared with
 * UTC "now"; the LinkGuard tables use {@code timestamptz}.
 */
@Service
public class UsageNumbers {

    /** Links that belong to someone other than an operator, or to nobody (made without an account). */
    private static final String OTHERS_LINKS =
            "SELECT u.* FROM urls u LEFT JOIN users o ON o.id = u.user_id WHERE o.role IS DISTINCT FROM 'ADMIN'";
    private static final String WEEK_AGO_UTC = "(now() AT TIME ZONE 'UTC') - interval '7 days'";

    public record UsagePeople(long signUps, long signUpsLast7Days, long verified) { }

    public record UsageLinks(long links, long madeLast7Days, long madeWithoutAccount, long creatorsLast7Days,
                        long visitedLast7Days, long visits) { }

    public record UsageChecks(Map<String, Long> linksByState, long checksLast7Days, long checksThatAskedAiLast7Days) { }

    public record UsageReports(long reports, long reportsLast7Days) { }

    public record Usage(Instant readAt, UsagePeople people, UsageLinks links, UsageChecks linkGuard, UsageReports reports) { }

    private final JdbcTemplate jdbc;

    public UsageNumbers(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Usage now() {
        UsagePeople people = jdbc.queryForObject("""
                SELECT count(*), count(*) FILTER (WHERE created_at > %s), count(*) FILTER (WHERE email_verified)
                FROM users WHERE role <> 'ADMIN'""".formatted(WEEK_AGO_UTC),
                (rs, n) -> new UsagePeople(rs.getLong(1), rs.getLong(2), rs.getLong(3)));
        UsageLinks links = jdbc.queryForObject("""
                SELECT count(*), count(*) FILTER (WHERE created_at > %1$s), count(*) FILTER (WHERE user_id IS NULL),
                       count(DISTINCT user_id) FILTER (WHERE created_at > %1$s),
                       count(*) FILTER (WHERE last_accessed_time > %1$s), coalesce(sum(click_count), 0)
                FROM (%2$s) others""".formatted(WEEK_AGO_UTC, OTHERS_LINKS),
                (rs, n) -> new UsageLinks(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6)));
        Map<String, Long> byState = new LinkedHashMap<>();
        jdbc.query("SELECT security_state, count(*) FROM (%s) others GROUP BY security_state ORDER BY security_state"
                .formatted(OTHERS_LINKS), rs -> {
            byState.put(rs.getString(1), rs.getLong(2));
        });
        UsageChecks checks = jdbc.queryForObject("""
                SELECT count(*), count(*) FILTER (WHERE r.ai_used)
                FROM link_scan_result r JOIN (%s) others ON others.id = r.url_id
                WHERE r.created_at > now() - interval '7 days'""".formatted(OTHERS_LINKS),
                (rs, n) -> new UsageChecks(byState, rs.getLong(1), rs.getLong(2)));
        UsageReports reports = jdbc.queryForObject("""
                SELECT count(*), count(*) FILTER (WHERE r.created_at > now() - interval '7 days')
                FROM link_report r JOIN (%s) others ON others.id = r.url_id""".formatted(OTHERS_LINKS),
                (rs, n) -> new UsageReports(rs.getLong(1), rs.getLong(2)));
        return new Usage(Instant.now(), people, links, checks, reports);
    }
}
