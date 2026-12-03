package com.shunyalink.safety.job;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Takes one claimed job to an outcome: run the stage (no connection held), then publish, retry or fail. Every
 * outcome is counted as {@code shunyalink.linkguard.scan.jobs{outcome}}, including the stale ones the fences reject.
 * After a verdict is committed, the {@link ScanPublicationListener}s hear about it.
 */
public class ScanJobProcessor {

    private static final Logger log = LoggerFactory.getLogger(ScanJobProcessor.class);

    private final ScanJobRepository jobs;
    private final ScanStage stage;
    private final RetryBackoff backoff;
    private final MeterRegistry metrics;
    private final List<ScanPublicationListener> listeners;

    public ScanJobProcessor(ScanJobRepository jobs, ScanStage stage, RetryBackoff backoff, MeterRegistry metrics) {
        this(jobs, stage, backoff, metrics, List.of());
    }

    public ScanJobProcessor(ScanJobRepository jobs, ScanStage stage, RetryBackoff backoff, MeterRegistry metrics,
                            List<ScanPublicationListener> listeners) {
        this.jobs = jobs;
        this.stage = stage;
        this.backoff = backoff;
        this.metrics = metrics;
        this.listeners = List.copyOf(listeners);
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
        JobOutcome outcome;
        try {
            outcome = jobs.publish(job, verdict);
        } catch (IllegalArgumentException oversized) { // thrown before anything is written
            return jobs.retryOrFail(job, "INVALID_VERDICT", backoff.delayFor(job.attempt()));
        }
        if (outcome == JobOutcome.PUBLISHED) {
            notifyListeners(job, verdict);
        }
        return outcome;
    }

    /** After the commit. Best effort: the verdict stands whatever a listener does. */
    private void notifyListeners(ClaimedJob job, ScanVerdict verdict) {
        for (ScanPublicationListener listener : listeners) {
            try {
                listener.published(job, verdict);
            } catch (RuntimeException e) {
                metrics.counter("shunyalink.linkguard.scan.listener_errors").increment();
                log.warn("LinkGuard: job {} was published, but a listener failed: {}", job.id(),
                        e.getClass().getSimpleName());
            }
        }
    }

    /** A code, never the message: messages can carry the URL or provider details. */
    private static String failureCode(RuntimeException e) {
        return e instanceof ScanFailedException failed ? failed.code() : e.getClass().getSimpleName();
    }
}
