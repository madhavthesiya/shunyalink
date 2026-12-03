package com.shunyalink.safety.scan;

import com.shunyalink.safety.SecurityState;
import com.shunyalink.safety.scan.UrlSignal.Strength;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * LinkGuard's policy v1 (plan PR 5): evidence in, a verdict out, by the first rule that matches. Every decision names
 * its rule and cites the evidence IDs it rests on, so any verdict can be explained ("held for review: STRONG_SIGNAL,
 * because of shape.brand_lookalike"). Pure: no I/O, so the whole table is unit-tested.
 *
 * <ol>
 *   <li>{@code SAFE_BROWSING_MATCH} → BLOCKED. An authoritative list says so.</li>
 *   <li>{@code AI_FLAGGED} → the configured outcome. A model alone should only raise REVIEW (ADR 0033); until REVIEW is
 *       enforced on the redirect path (plan PR 6) that would let visitors through links 3.4c blocked, so the
 *       outcome is a setting, {@code app.linkguard.policy.ai-flag-outcome}: BLOCKED now, REVIEW from PR 6.</li>
 *   <li>{@code STRONG_SIGNAL} → REVIEW. One strong shape signal (a brand lookalike, an IP host, …).</li>
 *   <li>{@code REPUTATION_UNAVAILABLE} → UNKNOWN. Safe Browsing couldn't be asked; we can't claim the link is fine.</li>
 *   <li>{@code WEAK_SIGNALS_COMBINED} → REVIEW. Two or more weak signals together.</li>
 *   <li>{@code NO_ADVERSE_EVIDENCE} → ALLOWED for 24 hours. The AI is advisory: if it was unavailable, that is
 *       recorded ({@code AI_UNAVAILABLE}), but it doesn't stop a verdict the other evidence supports.</li>
 * </ol>
 */
@Component
public class PolicyV1 {

    public static final String VERSION = "1";
    public static final Duration ALLOWED_FOR = Duration.ofHours(24);

    public static final String SAFE_BROWSING = "safe_browsing";
    public static final String AI = "ai";

    /** What Google Safe Browsing said. DISABLED means no key is configured (local development). */
    public enum Reputation { MATCH, NO_MATCH, UNAVAILABLE, DISABLED }

    /** What the AI said, if it was asked. */
    public enum AiOpinion { FLAGGED, CLEAR, UNAVAILABLE, NOT_ASKED }

    public record Evidence(Reputation reputation, List<UrlSignal> signals, AiOpinion ai) {
        public Evidence {
            Objects.requireNonNull(reputation, "reputation");
            Objects.requireNonNull(ai, "ai");
            signals = List.copyOf(signals);
        }
    }

    /**
     * @param rule        the rule that matched
     * @param reasonCodes what a person reads: the rule's own code first, then the evidence behind it
     * @param cites       the evidence IDs the rule rests on; each one is present in the scan's evidence
     */
    public record Decision(SecurityState state, String rule, List<String> reasonCodes, List<String> cites) {
        public Decision {
            reasonCodes = List.copyOf(reasonCodes);
            cites = List.copyOf(cites);
        }
    }

    private final SecurityState aiFlagOutcome;

    public PolicyV1(@Value("${app.linkguard.policy.ai-flag-outcome:BLOCKED}") SecurityState aiFlagOutcome) {
        if (aiFlagOutcome != SecurityState.BLOCKED && aiFlagOutcome != SecurityState.REVIEW) {
            throw new IllegalArgumentException("An AI flag can only block or hold for review, not " + aiFlagOutcome);
        }
        this.aiFlagOutcome = aiFlagOutcome;
    }

    public Decision decide(Evidence evidence) {
        if (evidence.reputation() == Reputation.MATCH) {
            return new Decision(SecurityState.BLOCKED, "SAFE_BROWSING_MATCH", List.of("SAFE_BROWSING_MATCH"),
                    List.of(SAFE_BROWSING));
        }
        if (evidence.ai() == AiOpinion.FLAGGED) {
            return new Decision(aiFlagOutcome, "AI_FLAGGED", List.of("AI_FLAGGED", "AI_PHISHING"), List.of(AI));
        }
        List<UrlSignal> strong = of(evidence, Strength.STRONG);
        if (!strong.isEmpty()) {
            return new Decision(SecurityState.REVIEW, "STRONG_SIGNAL", codes("STRONG_SIGNAL", strong), ids(strong));
        }
        if (evidence.reputation() == Reputation.UNAVAILABLE) {
            return new Decision(SecurityState.UNKNOWN, "REPUTATION_UNAVAILABLE",
                    List.of("REPUTATION_UNAVAILABLE", "SAFE_BROWSING_UNAVAILABLE"), List.of(SAFE_BROWSING));
        }
        List<UrlSignal> weak = of(evidence, Strength.WEAK);
        if (weak.size() >= 2) {
            return new Decision(SecurityState.REVIEW, "WEAK_SIGNALS_COMBINED", codes("WEAK_SIGNALS_COMBINED", weak),
                    ids(weak));
        }
        return allowed(evidence, weak);
    }

    private static Decision allowed(Evidence evidence, List<UrlSignal> weak) {
        List<String> reasons = new ArrayList<>(List.of("NO_ADVERSE_EVIDENCE"));
        List<String> cites = new ArrayList<>();
        if (evidence.reputation() == Reputation.NO_MATCH) {
            reasons.add("SAFE_BROWSING_CLEAR");
            cites.add(SAFE_BROWSING);
        } else {
            reasons.add("SAFE_BROWSING_DISABLED"); // said plainly: no reputation source was consulted
        }
        switch (evidence.ai()) {
            case CLEAR -> {
                reasons.add("AI_CLEAR");
                cites.add(AI);
            }
            case UNAVAILABLE -> {
                reasons.add("AI_UNAVAILABLE");
                cites.add(AI);
            }
            default -> { }
        }
        weak.forEach(signal -> reasons.add(signal.code())); // noted, but one weak signal alone doesn't hold a link
        weak.forEach(signal -> cites.add(signal.evidenceId()));
        return new Decision(SecurityState.ALLOWED, "NO_ADVERSE_EVIDENCE", reasons, cites);
    }

    private static List<UrlSignal> of(Evidence evidence, Strength strength) {
        return evidence.signals().stream().filter(s -> s.strength() == strength).toList();
    }

    private static List<String> codes(String rule, List<UrlSignal> signals) {
        List<String> codes = new ArrayList<>(List.of(rule));
        signals.forEach(s -> codes.add(s.code()));
        return codes;
    }

    private static List<String> ids(List<UrlSignal> signals) {
        return signals.stream().map(UrlSignal::evidenceId).toList();
    }
}
