package com.shunyalink.safety;

/**
 * What LinkGuard last concluded about a link's destination (ADR 0033). Separate from the link's lifecycle
 * {@code status}; stored as text, and the database allows exactly these values (V20).
 *
 * <p>Until REVIEW, PENDING and UNKNOWN are enforced on the redirect path (plan PR 6), only BLOCKED restricts visitors,
 * through its mirror {@code status = FLAGGED}.
 */
public enum SecurityState {
    /** Not yet assessed by LinkGuard's policy. Every link starts here until the creation path changes (plan PR 5). */
    LEGACY,
    /** First assessment still running. */
    PENDING,
    /** Policy allowed it, until {@code verdict_valid_until}. */
    ALLOWED,
    /** Ambiguous, or the AI suspects it: waiting for policy or a person. A model alone never goes beyond this. */
    REVIEW,
    /** Strong adverse evidence (an authoritative list, or an operator). Always mirrored as {@code status = FLAGGED}. */
    BLOCKED,
    /** Checks couldn't finish after retries. Never treated as allowed. */
    UNKNOWN
}
