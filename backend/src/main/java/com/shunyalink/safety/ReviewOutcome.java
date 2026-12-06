package com.shunyalink.safety;

/** A link's state after an operator's decision, and the version to quote for the next one. */
public record ReviewOutcome(SecurityState state, long securityVersion) {
}
