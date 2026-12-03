package com.shunyalink.safety;

import com.shunyalink.cache.RedirectCache;
import com.shunyalink.logging.LogSafe;
import com.shunyalink.safety.job.ClaimedJob;
import com.shunyalink.safety.job.ScanPublicationListener;
import com.shunyalink.safety.job.ScanVerdict;
import com.shunyalink.url.UrlRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * What happens when a link is found unsafe after it was created (roadmap 3.4c), whoever found it:
 * <ul>
 *   <li>the daily Safe Browsing re-check calls {@link #flag}, which blocks the link;</li>
 *   <li>a LinkGuard scan job publishes a BLOCKED verdict (the AI check, plan PR 4), and this hears about it
 *       ({@link #published}) once it's committed.</li>
 * </ul>
 * Either way the cached redirect is dropped, the block is counted ({@code shunyalink.links.flagged{source}}) and
 * logged without the URL.
 *
 * <p>The AI check itself no longer runs here. It used to be a task on the in-memory async pool, so a restart lost it
 * (threat T11); it's now a durable job ({@code safety/scan/LinkScanPipeline}, ADR 0031).
 */
@Service
public class LinkSafetyReview implements ScanPublicationListener {
    private static final Logger log = LoggerFactory.getLogger(LinkSafetyReview.class);
    static final long SECOND_EVICTION_DELAY_SECONDS = 5;

    private final UrlRepository links;
    private final RedirectCache redirectCache;
    private final MeterRegistry metrics;
    private final Executor secondEviction;

    @Autowired
    public LinkSafetyReview(UrlRepository links, RedirectCache redirectCache, MeterRegistry metrics) {
        this(links, redirectCache, metrics,
                CompletableFuture.delayedExecutor(SECOND_EVICTION_DELAY_SECONDS, TimeUnit.SECONDS));
    }

    LinkSafetyReview(UrlRepository links, RedirectCache redirectCache, MeterRegistry metrics, Executor secondEviction) {
        this.links = links;
        this.redirectCache = redirectCache;
        this.metrics = metrics;
        this.secondEviction = secondEviction;
    }

    /**
     * Blocks a link found unsafe after creation ({@code source}: today the daily Safe Browsing re-check). Sets the
     * security state to BLOCKED and its mirror status FLAGGED in one statement ({@link UrlRepository#block}).
     * Returns false if it was already blocked, or deleted meanwhile.
     */
    public boolean flag(String shortId, String url, String source) {
        if (links.block(shortId) == 0) {
            return false;
        }
        blocked(shortId, url, source);
        return true;
    }

    /** A scan job's verdict was committed. Only a block needs anything here; the queue already wrote the state. */
    @Override
    public void published(ClaimedJob job, ScanVerdict verdict) {
        if (verdict.decision() == SecurityState.BLOCKED) {
            blocked(job.shortId(), job.longUrl(), source(verdict));
        }
    }

    /** Which evidence blocked it, for {@code shunyalink.links.flagged{source}}: the same labels as before PR 5. */
    private static String source(ScanVerdict verdict) {
        if (verdict.reasonCodes().contains("SAFE_BROWSING_MATCH")) {
            return "safe_browsing";
        }
        return verdict.reasonCodes().contains("AI_FLAGGED") || verdict.aiUsed() ? "ai" : "scan";
    }

    private void blocked(String shortId, String url, String source) {
        metrics.counter("shunyalink.links.flagged", "source", source).increment();
        log.warn("Link flagged after creation: shortId={} host={} source={}",
                LogSafe.value(shortId), LogSafe.host(url), source);
        // A redirect that read the link just before the block can still be writing its cache entry. Drop the entry
        // now, and again a few seconds later, so a stale ACTIVE copy cannot keep redirecting for the cache's 24 hours.
        redirectCache.forgetQuietly(shortId);
        secondEviction.execute(() -> redirectCache.forgetQuietly(shortId));
    }
}
