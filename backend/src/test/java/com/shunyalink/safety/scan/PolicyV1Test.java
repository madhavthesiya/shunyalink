package com.shunyalink.safety.scan;

import com.shunyalink.safety.SecurityState;
import com.shunyalink.safety.scan.PolicyV1.AiOpinion;
import com.shunyalink.safety.scan.PolicyV1.Evidence;
import com.shunyalink.safety.scan.PolicyV1.Reputation;
import com.shunyalink.safety.scan.UrlSignal.Strength;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Policy v1 as a table: each rule, the conflicts between them (first match wins), and missing evidence. Signals are
 * written S:CODE (strong) or W:CODE (weak); "-" means none.
 */
class PolicyV1Test {

    private final PolicyV1 policy = new PolicyV1(SecurityState.BLOCKED);

    @ParameterizedTest(name = "[{index}] {0} + {1} + AI {2} → {3} by {4}")
    @CsvSource(delimiter = '|', textBlock = """
            # reputation | signals                               | AI          | state   | rule
            # each rule on its own
            MATCH        | -                                     | NOT_ASKED   | BLOCKED | SAFE_BROWSING_MATCH
            NO_MATCH     | -                                     | FLAGGED     | BLOCKED | AI_FLAGGED
            NO_MATCH     | S:BRAND_LOOKALIKE                     | CLEAR       | REVIEW  | STRONG_SIGNAL
            UNAVAILABLE  | -                                     | CLEAR       | UNKNOWN | REPUTATION_UNAVAILABLE
            NO_MATCH     | W:CREDENTIAL_WORDS W:DEEP_SUBDOMAINS  | CLEAR       | REVIEW  | WEAK_SIGNALS_COMBINED
            NO_MATCH     | -                                     | CLEAR       | ALLOWED | NO_ADVERSE_EVIDENCE
            # conflicts: the first matching rule wins
            MATCH        | -                                     | CLEAR       | BLOCKED | SAFE_BROWSING_MATCH
            MATCH        | S:BRAND_LOOKALIKE                     | FLAGGED     | BLOCKED | SAFE_BROWSING_MATCH
            NO_MATCH     | S:IP_LITERAL_HOST                     | FLAGGED     | BLOCKED | AI_FLAGGED
            UNAVAILABLE  | S:USERINFO_IN_URL                     | CLEAR       | REVIEW  | STRONG_SIGNAL
            UNAVAILABLE  | W:CREDENTIAL_WORDS W:DEEP_SUBDOMAINS  | CLEAR       | UNKNOWN | REPUTATION_UNAVAILABLE
            # missing evidence
            NO_MATCH     | -                                     | UNAVAILABLE | ALLOWED | NO_ADVERSE_EVIDENCE
            NO_MATCH     | -                                     | NOT_ASKED   | ALLOWED | NO_ADVERSE_EVIDENCE
            DISABLED     | -                                     | NOT_ASKED   | ALLOWED | NO_ADVERSE_EVIDENCE
            UNAVAILABLE  | -                                     | UNAVAILABLE | UNKNOWN | REPUTATION_UNAVAILABLE
            UNAVAILABLE  | -                                     | NOT_ASKED   | UNKNOWN | REPUTATION_UNAVAILABLE
            # one weak signal alone doesn't hold a link
            NO_MATCH     | W:SHORTENER_DESTINATION               | CLEAR       | ALLOWED | NO_ADVERSE_EVIDENCE
            """)
    void theFirstMatchingRuleDecides(Reputation reputation, String signals, AiOpinion ai, SecurityState state, String rule) {
        PolicyV1.Decision decision = policy.decide(new Evidence(reputation, signals(signals), ai));

        assertThat(decision.state()).isEqualTo(state);
        assertThat(decision.rule()).isEqualTo(rule);
        assertThat(decision.reasonCodes().getFirst()).as("the rule leads the reasons").isEqualTo(rule);
    }

    @Test
    void everyVerdictExceptAPlainAllow_citesTheEvidenceItRestsOn() {
        var lookalike = signals("S:BRAND_LOOKALIKE W:CREDENTIAL_WORDS");
        var decision = policy.decide(new Evidence(Reputation.NO_MATCH, lookalike, AiOpinion.CLEAR));

        assertThat(decision.cites()).containsExactly("shape.brand_lookalike");
        assertThat(decision.reasonCodes()).containsExactly("STRONG_SIGNAL", "BRAND_LOOKALIKE");
    }

    @Test
    void anAllow_saysWhatWasConsulted_includingAnAiThatWasUnavailable() {
        var decision = policy.decide(new Evidence(Reputation.NO_MATCH, List.of(), AiOpinion.UNAVAILABLE));

        assertThat(decision.reasonCodes()).containsExactly("NO_ADVERSE_EVIDENCE", "SAFE_BROWSING_CLEAR", "AI_UNAVAILABLE");
        assertThat(decision.cites()).containsExactly("safe_browsing", "ai");
    }

    @Test
    void withSafeBrowsingSwitchedOff_anAllowSaysSo() {
        var decision = policy.decide(new Evidence(Reputation.DISABLED, List.of(), AiOpinion.NOT_ASKED));

        assertThat(decision.reasonCodes()).containsExactly("NO_ADVERSE_EVIDENCE", "SAFE_BROWSING_DISABLED");
    }

    @Test
    void fromPr6_anAiFlagOnlyHoldsTheLinkForReview_aModelAloneNeverBlocks() {
        var reviewOnly = new PolicyV1(SecurityState.REVIEW);

        assertThat(reviewOnly.decide(new Evidence(Reputation.NO_MATCH, List.of(), AiOpinion.FLAGGED)).state())
                .isEqualTo(SecurityState.REVIEW);
        assertThat(reviewOnly.decide(new Evidence(Reputation.MATCH, List.of(), AiOpinion.FLAGGED)).state())
                .as("an authoritative list still blocks").isEqualTo(SecurityState.BLOCKED);
    }

    @Test
    void anAiFlag_canOnlyBlockOrHoldForReview() {
        assertThatThrownBy(() -> new PolicyV1(SecurityState.ALLOWED)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PolicyV1(SecurityState.UNKNOWN)).isInstanceOf(IllegalArgumentException.class);
    }

    private static List<UrlSignal> signals(String spec) {
        if (spec.isBlank() || spec.trim().equals("-")) {
            return List.of();
        }
        List<UrlSignal> out = new ArrayList<>();
        for (String item : Arrays.asList(spec.trim().split("\\s+"))) {
            Strength strength = item.startsWith("S:") ? Strength.STRONG : Strength.WEAK;
            out.add(new UrlSignal(item.substring(2), strength, Map.of()));
        }
        return out;
    }
}
