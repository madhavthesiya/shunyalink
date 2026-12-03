package com.shunyalink.safety;

import com.shunyalink.auth.EmailService;
import com.shunyalink.exception.TooManyRequestsException;
import com.shunyalink.rate.RateLimiterService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

import static java.util.stream.Collectors.groupingBy;

/**
 * Emails owners whose links were blocked (plan PR 9, ADR 0042): one email per owner, however many links. A block writes
 * {@code owner_notice_due} in its own statement, so no block is forgotten.
 *
 * <p>Claiming moves that time 15 minutes ahead, and only a sent email clears it. A failure or a crash is therefore tried
 * again, for a day. If the server dies between sending and clearing, the owner gets the email twice, which beats never.
 */
@Component
public class BlockedLinkNotice {
    private static final Logger log = LoggerFactory.getLogger(BlockedLinkNotice.class);

    private final JdbcTemplate jdbc;
    private final EmailService emails;
    private final RateLimiterService limits;

    public BlockedLinkNotice(JdbcTemplate jdbc, EmailService emails, RateLimiterService limits) {
        this.jdbc = jdbc;
        this.emails = emails;
        this.limits = limits;
    }

    private record Blocked(long linkId, String shortId, long ownerId, String email) {
    }

    @Scheduled(fixedDelayString = "${app.linkguard.notice-poll:1m}")
    public void tellOwners() {
        List<Blocked> due = jdbc.query("""
                UPDATE urls u SET owner_notice_due = now() + interval '15 minutes'
                  FROM users o
                 WHERE o.id = u.user_id AND u.owner_notice_due <= now() AND u.last_assessed_at > now() - interval '1 day'
                   AND o.security_emails AND (o.email_verified OR o.auth_provider = 'GOOGLE')
             RETURNING u.id, u.short_id, o.id AS owner, o.email
                """, (rs, row) -> new Blocked(rs.getLong("id"), rs.getString("short_id"), rs.getLong("owner"), rs.getString("email")));
        due.stream().collect(groupingBy(Blocked::ownerId)).forEach(this::tell);
    }

    private void tell(long ownerId, List<Blocked> links) {
        try {
            limits.checkLimit("rate:notice:" + ownerId, 5, 86_400); // someone making bad links on purpose can't use up our emails
            emails.sendBlockedLinks(links.getFirst().email(), links.stream().map(Blocked::shortId).sorted().toList());
        } catch (MailException | TooManyRequestsException e) {
            log.warn("A notice about {} blocked links wasn't sent ({}); it's due again in 15 minutes", links.size(), e.getClass().getSimpleName());
            return;
        }
        jdbc.batchUpdate("UPDATE urls SET owner_notice_due = NULL WHERE id = ?", links.stream().map(link -> new Object[]{link.linkId()}).toList());
    }
}
