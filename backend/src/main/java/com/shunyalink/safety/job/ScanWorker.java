package com.shunyalink.safety.job;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Polls the queue and runs claimed jobs on a small, bounded pool (ADR 0031). Every replica runs one; the queue's
 * {@code SKIP LOCKED} claims and lease tokens keep them from doing the same job's publication twice.
 *
 * <p>It claims only as many jobs as it has free slots, so nothing waits in memory: a job is either in the database
 * or being worked on. Stopping the worker (a deploy, a crash) loses no work. Unfinished jobs keep their lease until it
 * expires, then any replica claims them again.
 */
public final class ScanWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ScanWorker.class);

    private final ScanJobRepository jobs;
    private final ScanJobProcessor processor;
    private final int concurrency;
    private final Duration lease;
    private final Duration pollDelay;
    private final Duration shutdownWait;
    private final Semaphore freeSlots;
    private final MeterRegistry metrics;

    private ExecutorService workers;
    private volatile ScheduledExecutorService poller; // read by nudge() on request threads
    private volatile boolean running;

    public ScanWorker(ScanJobRepository jobs, ScanJobProcessor processor, int concurrency, Duration lease,
                      Duration pollDelay, Duration shutdownWait, MeterRegistry metrics) {
        if (concurrency < 1) {
            throw new IllegalArgumentException("A worker needs at least one slot");
        }
        this.jobs = jobs;
        this.processor = processor;
        this.concurrency = concurrency;
        this.lease = lease;
        this.pollDelay = pollDelay;
        this.shutdownWait = shutdownWait;
        this.freeSlots = new Semaphore(concurrency);
        this.metrics = metrics;
        this.workers = newWorkers();
    }

    /**
     * Claims as many due jobs as there are free slots and hands them to the pool. Returns how many it claimed.
     * The poller calls it on a fixed delay; tests call it directly.
     */
    public int pollOnce() {
        int free = freeSlots.drainPermits();
        if (free == 0) {
            return 0;
        }
        List<ClaimedJob> claimed;
        try {
            claimed = jobs.claim(free, lease);
        } catch (RuntimeException e) {
            freeSlots.release(free);
            throw e;
        }
        freeSlots.release(free - claimed.size());
        for (ClaimedJob job : claimed) {
            try {
                workers.execute(() -> runOne(job));
            } catch (RejectedExecutionException shuttingDown) {
                freeSlots.release(); // the lease expires and another replica takes the job
            }
        }
        return claimed.size();
    }

    private void runOne(ClaimedJob job) {
        try {
            processor.process(job);
        } catch (RuntimeException e) {
            // Usually the database: the job keeps its lease, which expires, and the job is claimed again.
            metrics.counter("shunyalink.linkguard.scan.errors").increment();
            log.warn("LinkGuard: scan job {} (link {}) could not be completed: {}", job.id(), job.urlId(),
                    e.getClass().getSimpleName());
        } finally {
            freeSlots.release();
        }
    }

    /** Free slots right now; {@code concurrency} when idle. */
    public int freeSlots() {
        return freeSlots.availablePermits();
    }

    // ─── lifecycle ───

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        if (workers.isShutdown()) {
            workers = newWorkers();
        }
        poller = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("linkguard-poll").factory());
        poller.scheduleWithFixedDelay(this::pollSafely, 0, pollDelay.toMillis(), TimeUnit.MILLISECONDS);
        running = true;
    }

    /**
     * Polls now instead of at the next tick, so a new link is checked within about a second rather than the poll delay.
     * Called after a link's transaction commits. It runs on the poller thread, so polls never overlap; if the worker
     * isn't running, the job simply waits for whichever replica polls next.
     */
    public void nudge() {
        ScheduledExecutorService current = poller;
        if (running && current != null) {
            try {
                current.execute(this::pollSafely);
            } catch (RejectedExecutionException stopping) {
                // shutting down: the job is a row, and another replica (or the next start) picks it up
            }
        }
    }

    private void pollSafely() {
        try {
            pollOnce();
        } catch (RuntimeException e) {
            metrics.counter("shunyalink.linkguard.scan.poll_errors").increment();
            log.warn("LinkGuard: claiming scan jobs failed: {}", e.getClass().getSimpleName());
        }
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        poller.shutdownNow();
        workers.shutdown(); // finish what's running, if it's quick; anything left is reclaimed after its lease
        try {
            if (!workers.awaitTermination(shutdownWait.toMillis(), TimeUnit.MILLISECONDS)) {
                workers.shutdownNow();
            }
        } catch (InterruptedException e) {
            workers.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private ExecutorService newWorkers() {
        return Executors.newFixedThreadPool(concurrency, Thread.ofPlatform().name("linkguard-scan-", 1).factory());
    }
}
