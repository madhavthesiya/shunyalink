package com.shunyalink.cp;

import com.shunyalink.logging.LogSafe;
import com.shunyalink.upstream.Upstream;
import com.shunyalink.upstream.Upstreams;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A CodeChef profile's stats, read from its public profile page (ADR 0057). CodeChef has no public API, and the
 * headless browser that used to read the page can't start on a 0.1-CPU host. The page carries the numbers in plain
 * HTML, so one GET and an HTML parser do the same job.
 *
 * <p>CodeChef sits behind Cloudflare, which can start refusing a server at any time. Three things keep that from
 * turning into a lasting block or an empty widget:
 * <ul>
 *   <li>stats are cached for 6 hours (they change after a contest, at most a few times a week), so a profile is fetched
 *       at most 4 times a day however often it is viewed;</li>
 *   <li>after a refusal (403, 429, or a page that isn't a profile, such as a challenge), no request goes to CodeChef
 *       for {@link #BACK_OFF}, or for as long as its {@code Retry-After} asks, up to 6 hours;</li>
 *   <li>the last stats read for each handle are kept for 30 days and shown, with their date, while CodeChef can't be
 *       asked. They are never cached as fresh.</li>
 * </ul>
 */
@Service
public class CodeChefService {
    private static final Logger log = LoggerFactory.getLogger(CodeChefService.class);

    static final Duration BACK_OFF = Duration.ofMinutes(30);
    private static final Duration LONGEST_BACK_OFF = Duration.ofHours(6);
    static final String LAST_KNOWN = "codechef-last-known";

    /**
     * Letters, digits, '_', '.' and '-', starting with a letter or digit, so a handle can't be "." or ".." and can't
     * change the path it is put into. Old CodeChef handles contain dots (gennady.korotkevich).
     */
    private static final Pattern VALID_HANDLE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_.-]{0,39}$");

    private final Upstream codechef;
    private final Cache lastKnown;
    private final String userAgent;
    private volatile long askAgainAfter;

    public CodeChefService(Upstreams upstreams, CacheManager caches, @Value("${app.frontend-url}") String siteUrl) {
        this.codechef = upstreams.codechef();
        this.lastKnown = caches.getCache(LAST_KNOWN);
        this.userAgent = "ShunyaLink/1.0 (+" + siteUrl + ")"; // who is asking, and where to find us
    }

    @Cacheable(value = "codechef-stats", key = "#handle", unless = "#result.containsKey('asOf')")
    public Map<String, Object> getStats(String handle) {
        if (handle == null || !VALID_HANDLE.matcher(handle).matches()) {
            log.debug("CodeChef: rejected an invalid handle");
            return withFallbacks(new HashMap<>());
        }
        Map<String, Object> stats;
        try {
            stats = fetch(handle);
        } catch (RuntimeException failure) {
            Map<String, Object> known = lastKnown(handle);
            if (known != null) {
                return known;
            }
            // Thrown, so never cached; the portfolio shows unavailablePlaceholder() and asks again next view.
            throw new PlatformUnavailableException("CodeChef", failure);
        }
        if (stats == null) {
            log.debug("CodeChef: no profile for handle={}", LogSafe.value(handle));
            return withFallbacks(new HashMap<>()); // an answer, cached like data
        }
        remember(handle, stats);
        return withFallbacks(stats);
    }

    /** The profile's stats, or null if CodeChef has no such profile. Throws if CodeChef can't or won't answer. */
    private Map<String, Object> fetch(String handle) {
        if (System.currentTimeMillis() < askAgainAfter) {
            throw new IllegalStateException("CodeChef refused us recently; not asking again yet");
        }
        ResponseEntity<String> page;
        try {
            page = codechef.call(client -> client.get().uri("/users/{handle}", handle)
                    .header(HttpHeaders.USER_AGENT, userAgent)
                    .retrieve()
                    .toEntity(String.class));
        } catch (HttpClientErrorException.Forbidden | HttpClientErrorException.TooManyRequests refused) {
            backOff(refused.getResponseHeaders(), "answered " + refused.getStatusCode().value());
            throw refused;
        }
        if (page.getStatusCode().is3xxRedirection()) {
            return null; // CodeChef sends an unknown handle to its home page
        }
        Map<String, Object> stats = page.getBody() == null ? null : parse(page.getBody());
        if (stats == null) {
            backOff(page.getHeaders(), "sent a page without a profile (a challenge, or a new layout)");
            throw new IllegalStateException("CodeChef sent a page without a profile");
        }
        return stats;
    }

    /** What a profile page says, or null if it isn't one: neither a rating nor a solved count is on it. */
    static Map<String, Object> parse(String html) {
        Document page = Jsoup.parse(html);
        Element rating = page.selectFirst(".rating-number"); // the first is the contest rating; a later one is DSA
        Element solved = page.select("h3").stream()
                .filter(heading -> heading.text().contains("Total Problems Solved"))
                .findFirst().orElse(null);
        if (rating == null && solved == null) {
            return null;
        }
        Map<String, Object> stats = new HashMap<>();
        Integer now = number(rating);
        if (now != null) {
            stats.put("rating", now);
        }
        Element stars = page.selectFirst(".rating-star");
        int starCount = stars == null ? 0 : stars.select("span").size();
        if (starCount > 0) {
            stats.put("starCount", starCount);
            stats.put("stars", "★".repeat(starCount));
        } else if (now != null) {
            stats.put("starCount", starCountForRating(now));
            stats.put("stars", "★".repeat(starCountForRating(now)));
        }
        page.select("small").stream()
                .filter(small -> small.text().contains("Highest Rating"))
                .findFirst().map(CodeChefService::number).ifPresent(best -> stats.put("maxRating", best));
        Element globalRank = page.selectFirst(".rating-ranks ul li a");
        if (globalRank != null && !globalRank.text().isBlank()) {
            stats.put("globalRank", globalRank.text().strip()); // a number, or "Inactive"
        }
        Integer total = number(solved);
        if (total != null) {
            stats.put("totalSolved", total);
        }
        return stats;
    }

    /** The digits in an element's text ("(Highest Rating 3191)" is 3191), or null if there are none. */
    private static Integer number(Element element) {
        if (element == null) {
            return null;
        }
        String digits = element.text().replaceAll("[^0-9]", "");
        return digits.isEmpty() || digits.length() > 9 ? null : Integer.parseInt(digits);
    }

    /** Stops every CodeChef request for a while, the way the refusal asked, so it doesn't turn into a lasting block. */
    private void backOff(HttpHeaders headers, String what) {
        Duration wait = BACK_OFF;
        String retryAfter = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (retryAfter != null && retryAfter.strip().matches("\\d{1,6}")) {
            Duration asked = Duration.ofSeconds(Long.parseLong(retryAfter.strip()));
            wait = asked.compareTo(wait) > 0 ? (asked.compareTo(LONGEST_BACK_OFF) > 0 ? LONGEST_BACK_OFF : asked) : wait;
        }
        askAgainAfter = System.currentTimeMillis() + wait.toMillis();
        log.warn("CodeChef {}: not asking it again for {} min", what, wait.toMinutes());
    }

    /** For tests that share one instance: forget a refusal. */
    void stopBackingOff() {
        askAgainAfter = 0;
    }

    // ─── last known stats ───

    private void remember(String handle, Map<String, Object> stats) {
        if (lastKnown == null) {
            return;
        }
        try {
            lastKnown.put(key(handle), new HashMap<>(Map.of("stats", new HashMap<>(stats), "readAt", Instant.now().toString())));
        } catch (RuntimeException redisDown) {
            log.debug("CodeChef: couldn't keep the last known stats ({})", redisDown.getClass().getSimpleName());
        }
    }

    /** The last stats read for this handle, with "asOf" saying when, or null if there are none. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> lastKnown(String handle) {
        if (lastKnown == null) {
            return null;
        }
        try {
            Map<String, Object> entry = lastKnown.get(key(handle), Map.class);
            if (entry == null || !(entry.get("stats") instanceof Map<?, ?> stats)) {
                return null;
            }
            Map<String, Object> known = withFallbacks(new HashMap<>((Map<String, Object>) stats));
            known.put("asOf", entry.get("readAt"));
            return known;
        } catch (RuntimeException redisDown) {
            return null;
        }
    }

    /** CodeChef handles ignore case: "Chef" and "chef" are one profile. */
    private static String key(String handle) {
        return handle.toLowerCase(Locale.ROOT);
    }

    // ─── what the widget shows ───

    /** What the CodeChef widget shows while CodeChef can't be asked: the widget stays, with "N/A" values. */
    static Map<String, Object> unavailablePlaceholder() {
        return withFallbacks(new HashMap<>());
    }

    /** Graceful fallbacks so the widget never disappears. */
    private static Map<String, Object> withFallbacks(Map<String, Object> result) {
        result.putIfAbsent("rating", "N/A");
        result.putIfAbsent("stars", "—");
        result.putIfAbsent("totalSolved", 0);
        return result;
    }

    private static int starCountForRating(int rating) {
        if (rating < 1400) return 1;
        if (rating < 1600) return 2;
        if (rating < 1800) return 3;
        if (rating < 2000) return 4;
        if (rating < 2200) return 5;
        if (rating < 2500) return 6;
        return 7;
    }
}
