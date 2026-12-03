package com.shunyalink.safety.job;

import com.shunyalink.safety.SecurityState;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The queue's pure rules: what a failure does to a link, backoff, and what counts as a verdict (ADR 0031). */
class ScanQueueRulesTest {

    @Test
    void aFailure_neverProducesAllowed_andNeverWeakensAVerdictThatHolds() {
        for (SecurityState state : SecurityState.values()) {
            assertThat(ScanJobRepository.afterFailure(state, false)).as(state + ", stale").isNotEqualTo(SecurityState.ALLOWED);
        }
        assertThat(ScanJobRepository.afterFailure(SecurityState.LEGACY, false)).isEqualTo(SecurityState.UNKNOWN);
        assertThat(ScanJobRepository.afterFailure(SecurityState.PENDING, false)).isEqualTo(SecurityState.UNKNOWN);
        assertThat(ScanJobRepository.afterFailure(SecurityState.ALLOWED, true)).isEqualTo(SecurityState.ALLOWED);
        assertThat(ScanJobRepository.afterFailure(SecurityState.REVIEW, false)).isEqualTo(SecurityState.REVIEW);
        assertThat(ScanJobRepository.afterFailure(SecurityState.BLOCKED, false)).isEqualTo(SecurityState.BLOCKED);
        assertThat(ScanJobRepository.afterFailure(SecurityState.UNKNOWN, false)).isEqualTo(SecurityState.UNKNOWN);
    }

    @Test
    void backoff_doublesUpToTheCap_andIsAlwaysAtLeastHalfTheStep() {
        var lowest = new RetryBackoff(Duration.ofSeconds(30), Duration.ofMinutes(10), () -> 0.0);
        var highest = new RetryBackoff(Duration.ofSeconds(30), Duration.ofMinutes(10), () -> 0.999_999);

        assertThat(List.of(1, 2, 3, 4, 5, 6).stream().map(lowest::delayFor).toList()).containsExactly(
                Duration.ofSeconds(15), Duration.ofSeconds(30), Duration.ofSeconds(60), Duration.ofSeconds(120),
                Duration.ofSeconds(240), Duration.ofSeconds(300));
        assertThat(highest.delayFor(1)).isBetween(Duration.ofMillis(29_990), Duration.ofSeconds(30));
        assertThat(highest.delayFor(50)).isBetween(Duration.ofMillis(599_990), Duration.ofMinutes(10));
    }

    @Test
    void aVerdict_mustBeAConclusion_andAnAllowNeedsAnExpiry() {
        assertThatThrownBy(() -> verdict(SecurityState.LEGACY, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> verdict(SecurityState.PENDING, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> verdict(SecurityState.ALLOWED, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> verdict(SecurityState.ALLOWED, Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThat(verdict(SecurityState.REVIEW, null).reasonCodes()).isEmpty();
    }

    private static ScanVerdict verdict(SecurityState decision, Duration allowedFor) {
        return new ScanVerdict(decision, "test", null, null, Map.of(), false, null, Instant.now(), allowedFor);
    }
}
