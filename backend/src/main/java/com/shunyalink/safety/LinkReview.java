package com.shunyalink.safety;

import com.shunyalink.exception.ConflictException;
import com.shunyalink.exception.NotFoundException;
import com.shunyalink.safety.scan.PolicyV1;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.List;

/** The operator's queue and decisions (plan PR 10, ADR 0050). */
@Service
public class LinkReview {

    private final JdbcTemplate jdbc;

    public LinkReview(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isOperator(long userId) {
        return Boolean.TRUE.equals(jdbc.query("SELECT role = 'ADMIN' FROM users WHERE id = ?",
                rs -> rs.next() ? rs.getBoolean(1) : false, userId));
    }

    /**
     * What needs a person, at most 100 links:
     * <ul>
     *   <li>links a check held, couldn't finish or blocked, that no decision has covered since their state last changed;</li>
     *   <li>links reported since their last decision (reports from the last 30 days).</li>
     * </ul>
     * Held links come first, because their owners are waiting; then the most reported.
     */
    public List<ReviewItem> queue() {
        return jdbc.query("""
                WITH decided AS (SELECT url_id, max(security_version) AS version, max(created_at) AS at
                                   FROM link_review_decision GROUP BY url_id),
                     reported AS (SELECT url_id, count(*) AS reports, array_agg(DISTINCT reason) AS reasons,
                                         (array_remove(array_agg(note ORDER BY created_at DESC, id DESC), NULL))[1:3] AS notes,
                                         max(created_at) AS latest
                                    FROM link_report WHERE created_at > now() - interval '30 days' GROUP BY url_id)
                SELECT u.short_id, u.long_url, u.title, u.security_state, u.security_version, u.last_assessed_at,
                       coalesce(r.reports, 0) AS reports, r.reasons, r.notes
                  FROM urls u
                  LEFT JOIN decided d ON d.url_id = u.id
                  LEFT JOIN reported r ON r.url_id = u.id
                 WHERE (u.security_state IN ('REVIEW', 'UNKNOWN', 'BLOCKED') AND (d.version IS NULL OR d.version < u.security_version))
                    OR (r.latest IS NOT NULL AND (d.at IS NULL OR r.latest > d.at))
                 ORDER BY u.security_state = 'REVIEW' DESC, coalesce(r.reports, 0) DESC, u.last_assessed_at NULLS FIRST, u.id
                 LIMIT 100
                """, (rs, row) -> new ReviewItem(rs.getString("short_id"), rs.getString("long_url"), rs.getString("title"),
                SecurityState.valueOf(rs.getString("security_state")), rs.getLong("security_version"),
                instant(rs.getTimestamp("last_assessed_at")), rs.getInt("reports"),
                strings(rs, "reasons").stream().map(ReportReason::valueOf).toList(), strings(rs, "notes")));
    }

    /**
     * Applies a decision to the link as the operator saw it, and records it, in one transaction. The link row is locked first,
     * so a check finishing at the same moment either lands before (and the decision is refused) or after.
     *
     * @throws NotFoundException  no such link
     * @throws ConflictException  the link changed since the operator looked
     */
    @Transactional
    public ReviewOutcome decide(String shortId, long operatorId, ReviewDecisionRequest request) {
        record Link(long id, String state, long version, int destinationVersion) { }
        Link link = jdbc.query("""
                SELECT id, security_state, security_version, destination_version FROM urls WHERE short_id = ? FOR NO KEY UPDATE
                """, rs -> rs.next() ? new Link(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getInt(4)) : null, shortId);
        if (link == null) {
            throw new NotFoundException("Link not found");
        }
        if (link.version() != request.securityVersion()) {
            throw new ConflictException("This link changed while you were looking. Reload the queue and decide again.");
        }
        boolean allow = request.decision() == ReviewDecision.ALLOW;
        if (allow) {
            // Allowed like a clean check: for as long as one would be, then checked again as usual. A pending block notice is
            // dropped, since there's no block to tell the owner about.
            jdbc.update("""
                    UPDATE urls SET security_state = 'ALLOWED', status = 'ACTIVE', security_version = security_version + 1,
                           verdict_valid_until = now() + make_interval(secs => ?::double precision), owner_notice_due = NULL
                     WHERE id = ?
                    """, (double) PolicyV1.ALLOWED_FOR.toSeconds(), link.id());
        } else {
            jdbc.update("""
                    UPDATE urls SET security_state = 'BLOCKED', status = 'FLAGGED', security_version = security_version + 1,
                           owner_notice_due = CASE WHEN security_state <> 'BLOCKED' AND user_id IS NOT NULL
                                                   THEN now() ELSE owner_notice_due END
                     WHERE id = ?
                    """, link.id());
        }
        long version = link.version() + 1;
        jdbc.update("""
                INSERT INTO link_review_decision (url_id, operator_id, decision, from_state, reason, security_version, destination_version)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, link.id(), operatorId, request.decision().name(), link.state(), request.reason().strip(), version,
                link.destinationVersion());
        return new ReviewOutcome(allow ? SecurityState.ALLOWED : SecurityState.BLOCKED, version);
    }

    private static List<String> strings(ResultSet rs, String column) throws SQLException {
        Array array = rs.getArray(column);
        return array == null ? List.of() : Arrays.stream((Object[]) array.getArray()).map(String::valueOf).toList();
    }

    private static java.time.Instant instant(Timestamp time) {
        return time == null ? null : time.toInstant();
    }
}
