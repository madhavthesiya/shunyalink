package com.shunyalink.safety;

import com.shunyalink.safety.job.ScanJobRepository;
import com.shunyalink.safety.job.ScanTrigger;
import com.shunyalink.safety.scan.UrlShapeSignals;
import com.shunyalink.url.SafeUrlFetcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * Keeps checking links after they're made (plan PR 9, ADR 0042): a page that was fine can turn dangerous when its domain
 * changes hands or it's broken into. Each link has its own due time, so a server that was asleep or restarting catches up,
 * where a nightly job would have been missed.
 *
 * <p>Claiming a link moves its due time 15 minutes ahead. That keeps other replicas away from it, and is also the retry: if
 * Google can't be asked, or this server dies, the link is simply due again.
 *
 * <p>An address can stay the same while its page starts sending visitors somewhere else (ADR 0043). So Google is asked about
 * the page they end up on too, and a change of site gets the link a full check. A change alone never blocks.
 *
 * <p>Cost: one free request to Google per {@value BATCH} links, so every link gets the same interval.
 */
@Component
public class LinkSafetyRecheck {
    private static final Logger log = LoggerFactory.getLogger(LinkSafetyRecheck.class);

    /** Each link is up to two URLs: its own, and where it leads. */
    static final int BATCH = SafeBrowsingClient.MAX_URLS_PER_REQUEST / 2;

    private final JdbcTemplate jdbc;
    private final SafeBrowsingClient safeBrowsing;
    private final LinkSafetyReview review;
    private final ScanJobRepository scans;
    private final SafeUrlFetcher fetcher;
    private final double intervalSeconds;

    public LinkSafetyRecheck(JdbcTemplate jdbc, SafeBrowsingClient safeBrowsing, LinkSafetyReview review, ScanJobRepository scans,
                             SafeUrlFetcher fetcher, @Value("${app.linkguard.recheck-every:6h}") String interval) {
        this.jdbc = jdbc;
        this.safeBrowsing = safeBrowsing;
        this.review = review;
        this.scans = scans;
        this.fetcher = fetcher;
        this.intervalSeconds = DurationStyle.detectAndParse(interval).toSeconds();
    }

    /** What one run did; {@code complete} is false if Safe Browsing couldn't be asked, so the run stopped early. */
    public record Result(int checked, int blocked, boolean complete) {
    }

    private record DueLink(long id, String shortId, String longUrl, SecurityState state, String landingSite) {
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
            Map<String, String> landings = landings(due);
            Optional<Set<String>> listed = safeBrowsing.findListed(
                    Stream.concat(due.stream().map(DueLink::longUrl), landings.values().stream()).distinct().toList());
            if (listed.isEmpty()) {
                // An unknown answer is not "all clear"
                log.warn("Re-check stopped: Safe Browsing couldn't be asked; {} links are due again in 15 minutes", due.size());
                return new Result(checked, blocked, false);
            }
            for (DueLink link : due) {
                String landing = landings.getOrDefault(link.longUrl(), link.longUrl());
                if (!listed.get().contains(link.longUrl()) && !listed.get().contains(landing)) {
                    stillFine(link, landings.get(link.longUrl()));
                } else if (review.flag(link.shortId(), link.longUrl(), "safe_browsing")) {
                    blocked++;
                }
            }
            checked += due.size();
        } while (due.size() == BATCH);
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
             RETURNING id, short_id, long_url, security_state, landing_site
                """, (rs, row) -> new DueLink(rs.getLong("id"), rs.getString("short_id"), rs.getString("long_url"),
                        SecurityState.valueOf(rs.getString("security_state")), rs.getString("landing_site")), BATCH);
    }

    /** Where each page sends its visitors, for those that could be asked. Eight at a time, each for at most 10 seconds. */
    private Map<String, String> landings(List<DueLink> due) {
        Map<String, String> landings = new ConcurrentHashMap<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            due.stream().map(DueLink::longUrl).distinct()
                    .forEach(url -> pool.execute(() -> fetcher.landing(url).ifPresent(to -> landings.put(url, to))));
        } // waits for all of them
        return landings;
    }

    private void stillFine(DueLink link, String landing) {
        String site = landing == null ? null : UrlShapeSignals.site(landing);
        // ±10%, so links that were made together don't stay due together
        jdbc.update("""
                UPDATE urls SET last_assessed_at = now(), next_scan_at = now() + make_interval(secs => ? * (0.9 + 0.2 * random())),
                       landing_site = COALESCE(?, landing_site),
                       verdict_valid_until = CASE WHEN security_state = 'ALLOWED' THEN now() + interval '24 hours' END
                 WHERE id = ?
                """, intervalSeconds, site, link.id());
        // UNKNOWN: its full check never finished, and Google can be reached now
        if (link.state() == SecurityState.UNKNOWN || (site != null && !site.equals(expectedSite(link, site)))) {
            scans.enqueue(link.id(), ScanTrigger.SCHEDULED);
        }
    }

    /**
     * Where the link led last time. The first time: its own site, so a page that changes within hours of its link being made is
     * noticed. A link from before LinkGuard has led where it leads for months: that becomes its starting point.
     */
    private static String expectedSite(DueLink link, String site) {
        if (link.landingSite() != null) {
            return link.landingSite();
        }
        return link.state() == SecurityState.LEGACY ? site : UrlShapeSignals.site(link.longUrl());
    }
}
