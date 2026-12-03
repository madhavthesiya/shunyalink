package com.shunyalink.safety.scan;

import com.shunyalink.cp.LlmIntegrationService;
import com.shunyalink.safety.SecurityState;
import com.shunyalink.safety.job.ScanFailedException;
import com.shunyalink.safety.job.ScanStage;
import com.shunyalink.safety.job.ScanTrigger;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Policy "0": today's AI rule, unchanged for visitors, on the queue (plan PR 4). */
class AiPhishingStageTest {
    private static final String URL = "https://paypa1-login.example/verify";
    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");

    private final LlmIntegrationService ai = mock(LlmIntegrationService.class);
    private final AiPhishingStage stage = new AiPhishingStage(ai, Clock.fixed(NOW, ZoneOffset.UTC));
    private final ScanStage.Target target = new ScanStage.Target(7, URL, 1, ScanTrigger.CREATED);

    @Test
    void phishing_blocks_asThe3_4cCheckDid() {
        when(ai.phishingVerdict(URL)).thenReturn(Optional.of(true));

        var verdict = stage.scan(target);

        assertThat(verdict.decision()).isEqualTo(SecurityState.BLOCKED);
        assertThat(verdict.reasonCodes()).containsExactly("AI_PHISHING");
        assertThat(verdict.policyVersion()).isEqualTo("0");
        assertThat(verdict.aiUsed()).isTrue();
        assertThat(verdict.observedAt()).isEqualTo(NOW);
    }

    @Test
    void clear_allowsForADay() {
        when(ai.phishingVerdict(URL)).thenReturn(Optional.of(false));

        var verdict = stage.scan(target);

        assertThat(verdict.decision()).isEqualTo(SecurityState.ALLOWED);
        assertThat(verdict.allowedFor()).isEqualTo(Duration.ofHours(24));
        assertThat(verdict.reasonCodes()).containsExactly("AI_CLEAR");
    }

    @Test
    void noVerdict_isAFailureToRetry_neverAClearResult() {
        when(ai.phishingVerdict(URL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> stage.scan(target)).isInstanceOf(ScanFailedException.class)
                .satisfies(e -> assertThat(((ScanFailedException) e).code()).isEqualTo("AI_UNAVAILABLE"));
    }

    @Test
    void theEvidence_neverContainsTheUrl() {
        when(ai.phishingVerdict(URL)).thenReturn(Optional.of(true));

        assertThat(stage.scan(target).evidence().toString()).doesNotContain("paypa1");
    }
}
