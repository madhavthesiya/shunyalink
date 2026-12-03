package com.shunyalink.safety;

import com.shunyalink.safety.job.ScanJobRepository;
import com.shunyalink.safety.job.ScanTrigger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps checking links after they're made (plan PR 9, ADR 0042): a page that was fine can turn dangerous when its domain
 * changes hands or it's broken into. Each link has its own due time, so a server that was asleep or restarting catches up,
 * where a nightly job would have been missed.
 *
 * <p>Claiming a link moves its due time 15 minutes ahead. That keeps other replicas away from it, and is also the retry: if
 * Google can't be asked, or this server dies, the link is simply due again.
 *
 * <p>Cost: one free request per {@value SafeBrowsingClient#MAX_URLS_PER_REQUEST} links, so every link gets the same interval.
 */
@Component
public class LinkSafetyRecheck {
    private static final Logger log = LoggerFactory.getLogger(LinkSafetyRecheck.class);

    private final JdbcTemplate jdbc;
    private final SafeBrowsingClient safeBrowsing;
    private final LinkSafetyReview review;
    private final ScanJobRepository scans;
    private final double intervalSeconds;

    public LinkSafetyRecheck(JdbcTemplate jdbc, SafeBrowsingClient safeBrowsing, LinkSafetyReview review, ScanJobRepository scans,
                             @Value("${app.linkguard.recheck-every:6h}") String interval) {
        this.jdbc = jdbc;
        this.safeBrowsing = safeBrowsing;
        this.review = review;
        this.scans = scans;
        this.intervalSeconds = DurationStyle.detectAndParse(interval).toSeconds();
    }

    /** What one run did; {@code complete} is false if Safe Browsing couldn't be asked, so the run stopped early. */
    public record Result(int checked, int blocked, boolean complete) {
    }

    private record DueLink(long id, String shortId, String longUrl, SecurityState state) {
    }

    @Scheduled(fixedDelayString = "${app.linkguard.recheck-poll:5m}")
    public Result recheckDueLinks() {
        if (!safeBrowsing.isEnabled()) {
            return new Result(0, 0, false);
        }
        int checked = 0;
        int blocked = 0;
        List<DueLink> due;
        do {
            due = claim();
            if (due.isEmpty()) {
                break;
            }
            Optional<Set<String>> listed = safeBrowsing.findListed(due.stream().map(DueLink::longUrl).distinct().toList());
            if (listed.isEmpty()) {
                // An unknown answer is not "all clear"
                log.warn("Re-check stopped: Safe Browsing couldn't be asked; {} links are due again in 15 minutes", due.size());
                return new Result(checked, blocked, false);
            }
            for (DueLink link : due) {
                if (!listed.get().contains(link.longUrl())) {
                    stillFine(link);
                } else if (review.flag(link.shortId(), link.longUrl(), "safe_browsing")) {
                    blocked++;
                }
            }
            checked += due.size();
        } while (due.size() == SafeBrowsingClient.MAX_URLS_PER_REQUEST);
        if (checked > 0) {
            log.info("Re-check: {} links checked, {} blocked", checked, blocked);
        }
        return new Result(checked, blocked, true);
    }

    private List<DueLink> claim() {
        return jdbc.query("""
                UPDATE urls SET next_scan_at = now() + interval '15 minutes'
                 WHERE id IN (SELECT id FROM urls
                               WHERE next_scan_at <= now() AND security_state <> 'BLOCKED'
                                 AND (expiry_time IS NULL OR expiry_time > (now() AT TIME ZONE 'UTC'))
                               ORDER BY next_scan_at LIMIT ? FOR UPDATE SKIP LOCKED)
             RETURNING id, short_id, long_url, security_state
                """, (rs, row) -> new DueLink(rs.getLong("id"), rs.getString("short_id"), rs.getString("long_url"),
                        SecurityState.valueOf(rs.getString("security_state"))), SafeBrowsingClient.MAX_URLS_PER_REQUEST);
    }

    private void stillFine(DueLink link) {
        // ±10%, so links that were made together don't stay due together
        jdbc.update("""
                UPDATE urls SET last_assessed_at = now(), next_scan_at = now() + make_interval(secs => ? * (0.9 + 0.2 * random())),
                       verdict_valid_until = CASE WHEN security_state = 'ALLOWED' THEN now() + interval '24 hours' END
                 WHERE id = ?
                """, intervalSeconds, link.id());
        if (link.state() == SecurityState.UNKNOWN) {
            scans.enqueue(link.id(), ScanTrigger.SCHEDULED); // its full check never finished; Google can be reached now
        }
    }
}
