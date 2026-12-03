package com.shunyalink.safety.job;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;

/**
 * Capped exponential backoff with "equal jitter": after attempt n, wait between half and all of
 * {@code min(cap, base × 2^(n-1))}. The random half spreads out a burst of failures (a provider outage fails every
 * job at once), and the fixed half means a retry never comes back almost immediately.
 */
public record RetryBackoff(Duration base, Duration cap, DoubleSupplier random) {

    public RetryBackoff(Duration base, Duration cap) {
        this(base, cap, () -> ThreadLocalRandom.current().nextDouble());
    }

    public RetryBackoff {
        if (base.isNegative() || base.isZero() || cap.compareTo(base) < 0) {
            throw new IllegalArgumentException("Backoff needs 0 < base <= cap");
        }
    }

    public Duration delayFor(int attempt) {
        long step = base.toMillis() << Math.min(Math.max(attempt - 1, 0), 20); // the shift is capped: no overflow
        long ceiling = Math.min(cap.toMillis(), step);
        long half = ceiling / 2;
        return Duration.ofMillis(ceiling - half + (long) (random.getAsDouble() * half));
    }
}
