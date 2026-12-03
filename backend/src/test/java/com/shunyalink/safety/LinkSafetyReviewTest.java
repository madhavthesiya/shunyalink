package com.shunyalink.safety;

import com.shunyalink.cache.RedirectCache;
import com.shunyalink.safety.job.ClaimedJob;
import com.shunyalink.safety.job.ScanTrigger;
import com.shunyalink.safety.job.ScanVerdict;
import com.shunyalink.url.UrlRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LinkSafetyReviewTest {
    private static final String URL = "https://paypa1-login.example/verify";

    private final UrlRepository links = mock(UrlRepository.class);
    private final RedirectCache redirectCache = mock(RedirectCache.class);
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    /** The delayed second eviction, captured so the test decides when it runs. */
    private final List<Runnable> laterEvictions = new ArrayList<>();
    private final LinkSafetyReview review = new LinkSafetyReview(links, redirectCache, metrics, laterEvictions::add);

    private double flagged(String source) {
        var counter = metrics.find("shunyalink.links.flagged").tag("source", source).counter();
        return counter == null ? 0 : counter.count();
    }

    @Test
    void flaggingALink_blocksIt_andDropsItsCachedRedirectNow_andAgainShortlyAfter() {
        when(links.block("evil")).thenReturn(1);

        assertThat(review.flag("evil", URL, "safe_browsing")).isTrue();

        verify(links).block("evil");
        verify(redirectCache).forgetQuietly("evil");
        // A redirect that read the link just before the flag may still write a stale ACTIVE entry: evict once more
        assertThat(laterEvictions).hasSize(1);
        laterEvictions.getFirst().run();
        verify(redirectCache, times(2)).forgetQuietly("evil");
        assertThat(flagged("safe_browsing")).isEqualTo(1);
    }

    @Test
    void aLinkAlreadyFlaggedOrDeleted_isNotTouchedAgain() {
        when(links.block("gone")).thenReturn(0);

        assertThat(review.flag("gone", URL, "safe_browsing")).isFalse();

        verify(redirectCache, never()).forgetQuietly("gone");
        assertThat(laterEvictions).isEmpty();
    }

    @Test
    void aBlockedVerdictFromTheQueue_dropsTheCachedRedirect_withoutWritingTheLinkAgain() {
        review.published(job("evil"), verdict(SecurityState.BLOCKED));

        verifyNoInteractions(links); // the queue already wrote the state, fenced
        verify(redirectCache).forgetQuietly("evil");
        laterEvictions.getFirst().run();
        verify(redirectCache, times(2)).forgetQuietly("evil");
        assertThat(flagged("ai")).isEqualTo(1);
    }

    @Test
    void anAllowedVerdictFromTheQueue_changesNothing() {
        review.published(job("fine"), verdict(SecurityState.ALLOWED));

        verifyNoInteractions(links, redirectCache);
        assertThat(laterEvictions).isEmpty();
    }

    private static ClaimedJob job(String shortId) {
        return new ClaimedJob(1, 7, shortId, 1, ScanTrigger.CREATED, 1, UUID.randomUUID(), URL);
    }

    private static ScanVerdict verdict(SecurityState decision) {
        return new ScanVerdict(decision, "0", null, List.of(), Map.of(), true, "llm", Instant.now(),
                decision == SecurityState.ALLOWED ? Duration.ofHours(24) : null);
    }
}
