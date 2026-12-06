package com.shunyalink.safety;

/** What an operator decided about a link (plan PR 10, ADR 0050). Stored as text; V25 allows exactly these values. */
public enum ReviewDecision {
    /** The link works again, and checks no longer hold it for the doubts the operator looked at. */
    ALLOW,
    /** The link is blocked everywhere, and only another decision lifts it. */
    BLOCK
}
