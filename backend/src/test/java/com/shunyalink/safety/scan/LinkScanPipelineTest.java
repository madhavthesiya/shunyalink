package com.shunyalink.safety.scan;

import com.shunyalink.cp.LlmIntegrationService;
import com.shunyalink.safety.SafeBrowsingClient;
import com.shunyalink.safety.SafeBrowsingClient.Verdict;
import com.shunyalink.safety.SecurityState;
import com.shunyalink.safety.job.ScanFailedException;
import com.shunyalink.safety.job.ScanStage;
import com.shunyalink.safety.job.ScanTrigger;
import com.shunyalink.safety.job.ScanVerdict;
import com.shunyalink.safety.scan.LinkScanPipeline.AiMode;
import com.shunyalink.url.SafeUrlFetcher;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The scan job's evidence gathering: Safe Browsing, URL shape, the AI by mode, then policy v1 (plan PR 5). */
class LinkScanPipelineTest {
    private static final String CLEAN = "https://example.com/recipes";
    private static final String LOOKALIKE = "https://paypa1-secure.com/login/s3cr3t-t0ken";
    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");

    private final SafeBrowsingClient safeBrowsing = mock(SafeBrowsingClient.class);
    private final LlmIntegrationService ai = mock(LlmIntegrationService.class);
    private final SafeUrlFetcher fetcher = mock(SafeUrlFetcher.class);

    private LinkScanPipeline pipeline(AiMode mode) {
        return new LinkScanPipeline(safeBrowsing, new UrlShapeSignals(), ai, new PolicyV1(SecurityState.BLOCKED), fetcher, mode,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static ScanStage.Target target(String url) {
        return new ScanStage.Target(7, url, 1, ScanTrigger.CREATED);
    }

    @Test
    void aCleanLink_isAllowedForADay_withEveryConsultedSourceNamed() {
        when(safeBrowsing.check(CLEAN)).thenReturn(Verdict.CLEAR);
        when(ai.phishingVerdict(CLEAN)).thenReturn(Optional.of(false));

        ScanVerdict verdict = pipeline(AiMode.ALL).scan(target(CLEAN));

        assertThat(verdict.decision()).isEqualTo(SecurityState.ALLOWED);
        assertThat(verdict.allowedFor()).isEqualTo(Duration.ofHours(24));
        assertThat(verdict.policyVersion()).isEqualTo("1");
        assertThat(verdict.reasonCodes()).containsExactly("NO_ADVERSE_EVIDENCE", "SAFE_BROWSING_CLEAR", "AI_CLEAR");
        assertThat(verdict.aiUsed()).isTrue();
        assertThat(verdict.observedAt()).isEqualTo(NOW);
    }

    @Test
    void everyCitedEvidenceId_isPresentInTheStoredEvidence_andNoneOfItIsTheUrl() {
        when(safeBrowsing.check(LOOKALIKE)).thenReturn(Verdict.CLEAR);
        when(ai.phishingVerdict(LOOKALIKE)).thenReturn(Optional.empty());

        ScanVerdict verdict = pipeline(AiMode.ALL).scan(target(LOOKALIKE));

        assertThat(verdict.decision()).isEqualTo(SecurityState.REVIEW);
        @SuppressWarnings("unchecked")
        Map<String, Object> items = (Map<String, Object>) verdict.evidence().get("items");
        @SuppressWarnings("unchecked")
        List<String> cites = (List<String>) verdict.evidence().get("cites");
        assertThat(verdict.evidence()).containsEntry("rule", "STRONG_SIGNAL");
        assertThat(cites).isNotEmpty();
        assertThat(items).containsKeys(cites.toArray(String[]::new));
        assertThat(items).containsKeys("safe_browsing", "ai");
        assertThat(verdict.evidence().toString()).doesNotContain("paypa1").doesNotContain("t0ken");
    }

    @Test
    void anAiOutage_doesNotStopAVerdict_theOtherEvidenceDecides_andTheGapIsRecorded() {
        when(safeBrowsing.check(CLEAN)).thenReturn(Verdict.CLEAR);
        when(ai.phishingVerdict(CLEAN)).thenReturn(Optional.empty());

        ScanVerdict verdict = pipeline(AiMode.ALL).scan(target(CLEAN));

        assertThat(verdict.decision()).isEqualTo(SecurityState.ALLOWED);
        assertThat(verdict.reasonCodes()).contains("AI_UNAVAILABLE");
    }

    @Test
    void aSafeBrowsingOutage_failsTheScan_soItIsRetried_neverAllowed() {
        when(safeBrowsing.check(CLEAN)).thenReturn(Verdict.UNAVAILABLE);

        assertThatThrownBy(() -> pipeline(AiMode.ALL).scan(target(CLEAN))).isInstanceOf(ScanFailedException.class)
                .satisfies(e -> assertThat(((ScanFailedException) e).code()).isEqualTo("SAFE_BROWSING_UNAVAILABLE"));
        verify(ai, never()).phishingVerdict(anyString());
    }

    @Test
    void aListedUrl_isBlocked_withoutSpendingAnAiCall() {
        when(safeBrowsing.check(CLEAN)).thenReturn(Verdict.UNSAFE);

        ScanVerdict verdict = pipeline(AiMode.ALL).scan(target(CLEAN));

        assertThat(verdict.decision()).isEqualTo(SecurityState.BLOCKED);
        assertThat(verdict.reasonCodes()).containsExactly("SAFE_BROWSING_MATCH");
        verify(ai, never()).phishingVerdict(anyString());
    }

    @Test
    void deterministicOnly_withTheAiOff_stillDecidesEveryCase() {
        when(safeBrowsing.check(anyString())).thenReturn(Verdict.CLEAR);
        LinkScanPipeline noAi = pipeline(AiMode.OFF);

        assertThat(noAi.scan(target(CLEAN)).decision()).isEqualTo(SecurityState.ALLOWED);
        assertThat(noAi.scan(target(LOOKALIKE)).decision()).isEqualTo(SecurityState.REVIEW);
        assertThat(noAi.scan(target(CLEAN)).aiUsed()).isFalse();
        verify(ai, never()).phishingVerdict(anyString());
    }

    @Test
    void inAmbiguousMode_theAiIsAskedOnlyAboutLinksWithASignal() {
        when(safeBrowsing.check(anyString())).thenReturn(Verdict.CLEAR);
        when(ai.phishingVerdict(LOOKALIKE)).thenReturn(Optional.of(true));
        LinkScanPipeline ambiguous = pipeline(AiMode.AMBIGUOUS);

        assertThat(ambiguous.scan(target(CLEAN)).aiUsed()).isFalse();
        verify(ai, never()).phishingVerdict(CLEAN);
        assertThat(ambiguous.scan(target(LOOKALIKE)).decision()).isEqualTo(SecurityState.BLOCKED); // AI flag, transitional
    }

    // ─── where the page sends visitors ───

    @Test
    void aCleanAddress_thatSendsVisitorsToAListedPage_isBlocked() {
        when(fetcher.landing(CLEAN)).thenReturn(Optional.of("https://landing.example/x"));
        when(safeBrowsing.check(CLEAN)).thenReturn(Verdict.CLEAR);
        when(safeBrowsing.check("https://landing.example/x")).thenReturn(Verdict.UNSAFE);

        ScanVerdict verdict = pipeline(AiMode.ALL).scan(target(CLEAN));

        assertThat(verdict.decision()).isEqualTo(SecurityState.BLOCKED);
        assertThat(verdict.reasonCodes()).containsExactly("SAFE_BROWSING_MATCH", "SENDS_ELSEWHERE");
    }

    @Test
    void theAddressAndTheAi_areJudgedByWhereVisitorsEndUp() {
        when(fetcher.landing(CLEAN)).thenReturn(Optional.of(LOOKALIKE));
        when(safeBrowsing.check(anyString())).thenReturn(Verdict.CLEAR);
        when(ai.phishingVerdict(LOOKALIKE)).thenReturn(Optional.of(false));

        ScanVerdict verdict = pipeline(AiMode.ALL).scan(target(CLEAN));

        assertThat(verdict.decision()).isEqualTo(SecurityState.REVIEW);
        assertThat(verdict.reasonCodes()).contains("BRAND_LOOKALIKE");
        assertThat(verdict.evidence().toString()).doesNotContain("paypa1");
        verify(ai, never()).phishingVerdict(CLEAN);
    }

    @Test
    void anotherPageOfTheSameSite_needsNoSecondLook() {
        when(fetcher.landing(CLEAN)).thenReturn(Optional.of("https://www.example.com/en/recipes"));
        when(safeBrowsing.check(CLEAN)).thenReturn(Verdict.CLEAR);

        assertThat(pipeline(AiMode.OFF).scan(target(CLEAN)).reasonCodes()).doesNotContain("SENDS_ELSEWHERE");
        verify(safeBrowsing, never()).check("https://www.example.com/en/recipes");
    }

    /** Two weak signals make a link REVIEW. A fact true of both addresses is still one fact. */
    @Test
    void aFactTrueOfBothAddresses_countsOnce() {
        String address = "https://example.com/login";
        when(fetcher.landing(address)).thenReturn(Optional.of("https://accounts.example.org/login"));
        when(safeBrowsing.check(anyString())).thenReturn(Verdict.CLEAR);

        ScanVerdict verdict = pipeline(AiMode.OFF).scan(target(address));

        assertThat(verdict.decision()).isEqualTo(SecurityState.ALLOWED);
    }

    @Test
    void noAnswerFromSafeBrowsing_countsAsUnavailable_neverAsClear() {
        assertThat(LinkScanPipeline.reputation(null)).isEqualTo(PolicyV1.Reputation.UNAVAILABLE);
    }
}
