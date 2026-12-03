package com.shunyalink.safety.job;

/**
 * Told about every verdict once it's committed, for the side effects that can't live in the publishing transaction:
 * dropping a cached redirect, counting a block, logging it. Best effort: a listener that throws is counted, and the
 * published verdict stands. (Versioned cache writes through an outbox replace this for the cache in plan PR 6.)
 */
@FunctionalInterface
public interface ScanPublicationListener {

    void published(ClaimedJob job, ScanVerdict verdict);
}
