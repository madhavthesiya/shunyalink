package com.shunyalink.safety.job;

import io.micrometer.core.instrument.MeterRegistry;

import java.time.Duration;
import java.util.Objects;

/**
 * Takes one claimed job to an outcome: run the stage (no connection held), then publish, retry or fail. Every
 * outcome is counted as {@code shunyalink.linkguard.scan.jobs{outcome}}, including the stale ones the fences reject.
 */
public class ScanJobProcessor {

    private final ScanJobRepository jobs;
    private final ScanStage stage;
    private final RetryBackoff backoff;
    private final MeterRegistry metrics;

    public ScanJobProcessor(ScanJobRepository jobs, ScanStage stage, RetryBackoff backoff, MeterRegistry metrics) {
        this.jobs = jobs;
        this.stage = stage;
        this.backoff = backoff;
        this.metrics = metrics;
    }

    public JobOutcome process(ClaimedJob job) {
        JobOutcome outcome = run(job);
        metrics.counter("shunyalink.linkguard.scan.jobs", "outcome", outcome.name()).increment();
        return outcome;
    }

    private JobOutcome run(ClaimedJob job) {
        if (job.attempt() > jobs.maxAttempts()) {
            // The previous holder's lease ran out on the last attempt: it died mid-scan. Don't run another time.
            return jobs.retryOrFail(job, "LEASE_EXPIRED", Duration.ZERO);
        }
        ScanVerdict verdict;
        try {
            verdict = Objects.requireNonNull(stage.scan(new ScanStage.Target(job.urlId(), job.longUrl(),
                    job.destinationVersion(), job.trigger())), "The stage returned no verdict");
        } catch (RuntimeException e) {
            return jobs.retryOrFail(job, failureCode(e), backoff.delayFor(job.attempt()));
        }
        try {
            return jobs.publish(job, verdict);
        } catch (IllegalArgumentException oversized) { // thrown before anything is written
            return jobs.retryOrFail(job, "INVALID_VERDICT", backoff.delayFor(job.attempt()));
        }
    }

    /** A code, never the message: messages can carry the URL or provider details. */
    private static String failureCode(RuntimeException e) {
        return e instanceof ScanFailedException failed ? failed.code() : e.getClass().getSimpleName();
    }
}
