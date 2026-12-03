package com.shunyalink.safety;

import com.shunyalink.safety.SafeBrowsingClient.Verdict;
import com.shunyalink.safety.scan.PolicyV1;
import com.shunyalink.safety.scan.UrlShapeSignals;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Before a link exists: Safe Browsing plus URL shape, policy v1 without the AI (plan PR 5). The AI runs afterwards, as a
 * scan job.
 */
class LinkSafetyCheckTest {
    private static final String URL = "https://example.com/landing";
    private static final String LOOKALIKE = "https://paypa1.com/landing";

    private final SafeBrowsingClient safeBrowsing = mock(SafeBrowsingClient.class);
    private final LinkSafetyCheck check =
            new LinkSafetyCheck(safeBrowsing, new UrlShapeSignals(), new PolicyV1(SecurityState.BLOCKED));

    @Test
    void aUrlOnGooglesLists_isRefused() {
        when(safeBrowsing.check(URL)).thenReturn(Verdict.UNSAFE);

        assertThat(check.assess(URL).refused()).isTrue();
    }

    @Test
    void aCleanUrl_startsAllowed_soItWorksAtOnce() {
        when(safeBrowsing.check(URL)).thenReturn(Verdict.CLEAR);

        var assessment = check.assess(URL);
        assertThat(assessment.refused()).isFalse();
        assertThat(assessment.initialState()).isEqualTo(SecurityState.ALLOWED);
    }

    @Test
    void aLookalike_startsHeldForReview_withoutAnyAiCall() {
        when(safeBrowsing.check(LOOKALIKE)).thenReturn(Verdict.CLEAR);

        var assessment = check.assess(LOOKALIKE);
        assertThat(assessment.initialState()).isEqualTo(SecurityState.REVIEW);
        assertThat(assessment.decision().reasonCodes()).contains("BRAND_LOOKALIKE");
    }

    @Test
    void whenSafeBrowsingCantBeAsked_theLinkIsCreated_butStartsUnknown_neverAllowed() {
        when(safeBrowsing.check(URL)).thenReturn(Verdict.UNAVAILABLE);

        var assessment = check.assess(URL);
        assertThat(assessment.refused()).isFalse();
        assertThat(assessment.initialState()).isEqualTo(SecurityState.UNKNOWN);
    }

    @Test
    void withSafeBrowsingSwitchedOff_aCleanUrlStartsAllowed_andTheReasonSaysSo() {
        when(safeBrowsing.check(URL)).thenReturn(Verdict.DISABLED);

        var assessment = check.assess(URL);
        assertThat(assessment.initialState()).isEqualTo(SecurityState.ALLOWED);
        assertThat(assessment.decision().reasonCodes()).contains("SAFE_BROWSING_DISABLED");
    }
}
