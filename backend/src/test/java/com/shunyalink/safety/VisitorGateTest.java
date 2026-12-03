package com.shunyalink.safety;

import com.shunyalink.safety.VisitorGate.Enforcement;
import com.shunyalink.safety.VisitorGate.Visit;
import com.shunyalink.url.LinkStatus;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What enforcement would do is tested on every path in EnforcementIntegrationTest; this is the observing half. */
class VisitorGateTest {

    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private final VisitorGate observing = new VisitorGate(Enforcement.OBSERVE, metrics);

    @Test
    void observing_onlyStopsBlockedLinks_andCountsTheVisitsEnforcementWouldStop() {
        for (SecurityState state : SecurityState.values()) {
            assertThat(observing.visit(LinkStatus.ACTIVE, state)).as(state.name())
                    .isEqualTo(state == SecurityState.BLOCKED ? Visit.BLOCKED : Visit.OPEN);
        }
        assertThat(metrics.find("shunyalink.linkguard.would_restrict").counters()).hasSize(3); // PENDING, REVIEW, UNKNOWN
    }

    @Test
    void aLinkFlaggedByTheRollbackBuild_isBlocked_whateverItsSecurityState() {
        assertThat(observing.decide(LinkStatus.FLAGGED, SecurityState.ALLOWED)).isEqualTo(Visit.BLOCKED);
    }
}
