package com.shunyalink.safety.job;

/**
 * The work done for one job: look at a destination and conclude something about it. Runs with no transaction and
 * no database connection held, so it may take seconds (provider calls) without starving the 2-connection pool.
 *
 * <p>Throwing means "couldn't conclude": the job is retried with backoff, and after the last attempt the link is
 * never treated as allowed (ADR 0031). Throw {@link ScanFailedException} to record a specific failure code.
 * Real stages arrive in plan PRs 4 and 5; until then the worker is off and no stage exists in production.
 */
@FunctionalInterface
public interface ScanStage {

    ScanVerdict scan(Target target);

    /** What a stage gets to see. Deliberately small: no owner, no analytics. */
    record Target(long urlId, String url, int destinationVersion, ScanTrigger trigger) {
    }
}
