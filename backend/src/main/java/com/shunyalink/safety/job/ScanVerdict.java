package com.shunyalink.safety.job;

import com.shunyalink.safety.SecurityState;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * What a stage concluded about one destination, with the evidence for it.
 *
 * @param decision   ALLOWED, REVIEW, BLOCKED or UNKNOWN (LEGACY and PENDING describe links, not conclusions)
 * @param allowedFor how long an ALLOWED verdict stays valid; required for ALLOWED, ignored otherwise
 * @param evidence   bounded facts and hashes only, never page content; at most 12 KB as JSON (V21 backs it up)
 */
public record ScanVerdict(SecurityState decision, String policyVersion, String riskBand, List<String> reasonCodes,
                          Map<String, Object> evidence, boolean aiUsed, String provider, Instant observedAt,
                          Duration allowedFor) {

    private static final Set<SecurityState> CONCLUSIONS =
            Set.of(SecurityState.ALLOWED, SecurityState.REVIEW, SecurityState.BLOCKED, SecurityState.UNKNOWN);

    public ScanVerdict {
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(policyVersion, "policyVersion");
        Objects.requireNonNull(observedAt, "observedAt");
        if (!CONCLUSIONS.contains(decision)) {
            throw new IllegalArgumentException("A scan can't conclude " + decision);
        }
        if (decision == SecurityState.ALLOWED && (allowedFor == null || allowedFor.isNegative() || allowedFor.isZero())) {
            throw new IllegalArgumentException("An ALLOWED verdict needs a validity period");
        }
        reasonCodes = reasonCodes == null ? List.of() : List.copyOf(reasonCodes);
        evidence = evidence == null ? Map.of() : Map.copyOf(evidence);
    }
}
