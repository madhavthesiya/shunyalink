package com.shunyalink.url;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.shunyalink.exception.NotFoundException;
import com.shunyalink.exception.GoneException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.util.HtmlUtils;
import java.net.URI;
import com.shunyalink.util.UtcTimes;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import com.shunyalink.safety.SecurityState;
import com.shunyalink.safety.VisitorGate;
import com.shunyalink.safety.VisitorGate.Visit;
import com.shunyalink.analytics.AnalyticsClickRecorder;
import com.shunyalink.cache.RedirectCache;
import com.shunyalink.security.ClientIpResolver;

@RestController
@Tag(name = "Redirect & Previews", description = "Endpoints for handling short URL redirects and social media rich previews (OG tags)")
public class RedirectController {

    private static final String DEFAULT_TITLE = "ShunyaLink | Smart URL Shortener & Digital Identity";
    private static final String DEFAULT_DESCRIPTION =
            "AI-secured short link by ShunyaLink — smart URL shortener with analytics and Bio-Link profiles.";
    private static final String PROTECTED_TITLE = "Password-protected link | ShunyaLink";
    private static final String PROTECTED_DESCRIPTION =
            "This link is password-protected. Open it to enter the password.";
    /** A page that stands between a visitor and a destination, and what link previews say about it. */
    private record Stop(String page, String title, String description) {
    }

    private static final Map<Visit, Stop> STOPS = Map.of(
            Visit.BLOCKED, new Stop("/blocked/", "Blocked link | ShunyaLink",
                    "This link was blocked: ShunyaLink's safety checks flagged its destination as unsafe."),
            Visit.CHECKING, new Stop("/checking/", "Link being checked | ShunyaLink",
                    "ShunyaLink is checking that this link's destination is safe."),
            Visit.DELAYED, new Stop("/delayed/", "Safety check delayed | ShunyaLink",
                    "ShunyaLink couldn't finish checking this link's destination."));

    private final UrlService urlService;
    private final UrlRepository urlRepository;
    private final AnalyticsClickRecorder analyticsService;
    private final RedirectCache redirectCache;
    private final ClientIpResolver clientIpResolver;
    private final VisitorGate gate;

    @Value("${app.frontend-url:http://localhost:3000}")
    private String frontendUrl;

    /** Where short links live. Previews name it instead of the request's host, so a new domain is only a settings change. */
    @Value("${app.base-url}")
    private String baseUrl;

    public RedirectController(UrlService urlService, UrlRepository urlRepository,
                              AnalyticsClickRecorder analyticsService,
                              RedirectCache redirectCache,
                              ClientIpResolver clientIpResolver, VisitorGate gate) {
        this.gate = gate;
        this.urlService = urlService;
        this.urlRepository = urlRepository;
        this.analyticsService = analyticsService;
        this.redirectCache = redirectCache;
        this.clientIpResolver = clientIpResolver;
    }

    @Operation(summary = "Redirect or Social Preview", description = "Handles the core redirection logic. Detects social media bots (WhatsApp, Twitter, FB) and returns OG tags for rich previews. Otherwise, redirects to the target URL (or password challenge).")
    @GetMapping("/{shortId}")
    public ResponseEntity<?> redirect(@PathVariable String shortId, HttpServletRequest request) {

        // Redis down or tripped breaker = cache miss; PostgreSQL stays authoritative
        Map<Object, Object> cached = redirectCache.entries(shortId);
        Link link = fromCache(cached);
        if (link == null || (!redirectCache.isFresh(cached) && !databaseRecentlyDown() && redirectCache.claimRefresh(shortId))) {
            link = load(shortId, link);
        }
        if (link.expiry() != null && link.expiry().isBefore(Instant.now())) {
            throw new GoneException("Short URL has expired");
        }

        // Social Bot Detection for Rich Previews (WhatsApp, Twitter, FB, etc.)
        boolean socialBot = isSocialBot(request.getHeader("User-Agent"));

        // The safety decision comes first: not even the right password, and no preview, may lead past it (3.4c, ADR 0038)
        Stop stop = STOPS.get(gate.visit(link.status(), link.securityState()));
        if (stop != null) {
            String page = frontendUrl + stop.page() + shortId;
            if (socialBot) {
                return socialPreview(stop.title(), stop.description(), page, shortId);
            }
            return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(page)).build();
        }

        // Password check comes first: the User-Agent is client-controlled, so "being a bot"
        // must never unlock the destination of a protected link.
        if (link.hasPassword()) {
            String challengeUrl = frontendUrl + "/p/" + shortId;
            if (socialBot) {
                return socialPreview(PROTECTED_TITLE, PROTECTED_DESCRIPTION, challengeUrl, shortId);
            }
            // Redirect to the frontend password challenge page
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(challengeUrl))
                    .build();
        }

        if (socialBot) {
            analyticsService.recordPreview(link.id(), shortId, clientIpResolver.resolve(request),
                    request.getHeader("User-Agent"), request.getHeader("Referer"));
            String displayTitle = (link.title() != null && !link.title().isBlank()) ? link.title() : DEFAULT_TITLE;
            return socialPreview(displayTitle, DEFAULT_DESCRIPTION, link.longUrl(), shortId);
        }

        // Record Analytics with IP (Only for non-password links here)
        // Password links are recorded in UrlController.resolvePassword instead
        if (!request.getMethod().equals("HEAD")) { // a link checker looking where it leads, our own included
            analyticsService.recordClick(link.id(), shortId, clientIpResolver.resolve(request), request.getHeader("User-Agent"), request.getHeader("Referer"));
        }

        // No password -> Proceed with normal redirect (Fix #3: use longUrl directly, no redundant getLongUrl call)
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(link.longUrl()))
                .build();
    }

    /** What a redirect needs to know about a link, from the cache or PostgreSQL. */
    private record Link(long id, String longUrl, boolean hasPassword, LinkStatus status, SecurityState securityState,
                        String title, Instant expiry) {
    }

    /**
     * The cached link, or null. An old or incomplete entry must reload the whole snapshot: never attach a new ID to an old
     * URL, and never assume a link without a security state is safe.
     */
    private static Link fromCache(Map<Object, Object> cached) {
        try {
            String longUrl = (String) cached.get("longUrl");
            String hasPassword = (String) cached.get("hasPassword");
            String expiry = (String) cached.get("expiryTime");
            long id = Long.parseLong((String) cached.get("urlId"));
            if (id <= 0 || longUrl.isBlank() || !(hasPassword.equals("true") || hasPassword.equals("false"))) {
                return null;
            }
            return new Link(id, longUrl, hasPassword.equals("true"), LinkStatus.valueOf((String) cached.get("status")),
                    SecurityState.valueOf((String) cached.get("securityState")), (String) cached.get("title"),
                    expiry == null || expiry.isEmpty() ? null : UtcTimes.parse(expiry));
        } catch (RuntimeException missingOrInvalid) {
            return null;
        }
    }

    /**
     * After PostgreSQL fails to answer, cached links are served as last known for this long without asking it again.
     * Otherwise, while it's down, one visitor per link every few seconds would wait out the driver's timeout (up to 5 s)
     * only to get the same answer (release check 9). A link that isn't cached still asks: it has nothing else.
     */
    static final Duration DATABASE_RETRY = Duration.ofSeconds(15);
    private volatile long askDatabaseAfter;

    private boolean databaseRecentlyDown() {
        return System.currentTimeMillis() < askDatabaseAfter;
    }

    /** PostgreSQL's answer, cached either way. If it can't be asked, the last known answer keeps the link working. */
    private Link load(String shortId, Link lastKnown) {
        if (lastKnown == null && redirectCache.isKnownMissing(shortId)) {
            throw new NotFoundException("URL not found");
        }
        Instant readAt = Instant.now();
        Optional<UrlEntity> found;
        try {
            found = urlRepository.findByShortId(shortId);
        } catch (DataAccessException | TransactionException databaseDown) {
            askDatabaseAfter = System.currentTimeMillis() + DATABASE_RETRY.toMillis();
            if (lastKnown == null) {
                throw databaseDown;
            }
            return lastKnown;
        }
        if (found.isEmpty()) {
            redirectCache.forgetQuietly(shortId); // deleted, and its eviction was lost
            redirectCache.rememberMissing(shortId);
            throw new NotFoundException("URL not found");
        }
        UrlEntity link = found.get();
        redirectCache.storeQuietly(link, readAt);
        return new Link(link.getId(), link.getLongUrl(), link.getPassword() != null, link.getStatus(), link.getSecurityState(),
                link.getTitle(), link.getExpiryTime());
    }

    private boolean isSocialBot(String ua) {
        if (ua == null) return false;
        String lowerUa = ua.toLowerCase();
        return lowerUa.contains("whatsapp") || 
               lowerUa.contains("facebookexternalhit") || 
               lowerUa.contains("twitterbot") || 
               lowerUa.contains("slackbot") || 
               lowerUa.contains("linkedinbot") || 
               lowerUa.contains("discordbot") ||
               lowerUa.contains("telegrambot");
    }

    private ResponseEntity<String> socialPreview(String title, String description, String targetUrl, String shortId) {
        return ResponseEntity.ok()
                .header("Content-Type", "text/html; charset=UTF-8")
                .body(generateSocialHtml(title, description, targetUrl, shortId));
    }

    /**
     * Every interpolated value is HTML-escaped: titles come from users or scraped pages,
     * the target URL from users, and the short id from the path.
     */
    private String generateSocialHtml(String rawTitle, String rawDescription, String rawTargetUrl, String shortId) {
        String displayTitle = HtmlUtils.htmlEscape(rawTitle);
        String description = HtmlUtils.htmlEscape(rawDescription);
        String targetUrl = HtmlUtils.htmlEscape(rawTargetUrl);

        // Both from settings: behind a proxy the request says plain http, and its Host header is the visitor's to choose
        String url = HtmlUtils.htmlEscape(baseUrl + "/" + shortId);
        String imageUrl = HtmlUtils.htmlEscape(frontendUrl + "/logo-social.png");

        return "<!DOCTYPE html>\n" +
                "<html>\n" +
                "<head>\n" +
                "    <title>" + displayTitle + "</title>\n" +
                "    <meta name=\"description\" content=\"" + description + "\">\n" +
                "    <meta property=\"og:title\" content=\"" + displayTitle + "\">\n" +
                "    <meta property=\"og:description\" content=\"" + description + "\">\n" +
                "    <meta property=\"og:image\" content=\"" + imageUrl + "\">\n" +
                "    <meta property=\"og:url\" content=\"" + url + "\">\n" +
                "    <meta property=\"og:type\" content=\"website\">\n" +
                "    <meta name=\"twitter:card\" content=\"summary_large_image\">\n" +
                "    <meta name=\"twitter:title\" content=\"" + displayTitle + "\">\n" +
                "    <meta name=\"twitter:description\" content=\"" + description + "\">\n" +
                "    <meta name=\"twitter:image\" content=\"" + imageUrl + "\">\n" +
                "    <meta http-equiv=\"refresh\" content=\"0;url=" + targetUrl + "\">\n" +
                "</head>\n" +
                "<body>\n" +
                "    <p>Redirecting to <a href=\"" + targetUrl + "\">" + targetUrl + "</a>...</p>\n" +
                "</body>\n" +
                "</html>";
    }
}
