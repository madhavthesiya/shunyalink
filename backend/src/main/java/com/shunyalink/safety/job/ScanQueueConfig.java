package com.shunyalink.safety.job;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Duration;

/**
 * The scan queue's beans (ADR 0031). The repository always exists, so link creation can enqueue in its own
 * transaction. The processor needs a {@link ScanStage}: with none, startup fails, so nothing can quietly run a
 * placeholder against production links.
 *
 * <p>The worker (the poller) runs only with {@code app.linkguard.worker.enabled=true} <em>and</em> scheduling on.
 * application.properties turns it on; tests turn scheduling off and drive the processor themselves.
 */
@Configuration(proxyBeanMethods = false)
class ScanQueueConfig {

    @Bean
    ScanJobRepository scanJobRepository(JdbcTemplate jdbc, PlatformTransactionManager transactions,
            @Value("${app.linkguard.queue.max-attempts:3}") int maxAttempts) {
        return new ScanJobRepository(jdbc, transactions, maxAttempts);
    }

    @Bean
    ScanJobProcessor scanJobProcessor(ScanJobRepository jobs, ScanStage stage, MeterRegistry metrics,
            ObjectProvider<ScanPublicationListener> listeners,
            @Value("${app.linkguard.queue.retry-base:30s}") String retryBase,
            @Value("${app.linkguard.queue.retry-cap:10m}") String retryCap) {
        var backoff = new RetryBackoff(DurationStyle.detectAndParse(retryBase), DurationStyle.detectAndParse(retryCap));
        return new ScanJobProcessor(jobs, stage, backoff, metrics, listeners.orderedStream().toList());
    }

    @Bean
    @ConditionalOnProperty(name = "app.linkguard.worker.enabled", havingValue = "true")
    @ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
    ScanWorker scanWorker(ScanJobRepository jobs, ScanJobProcessor processor, MeterRegistry metrics,
            @Value("${app.linkguard.worker.concurrency:2}") int concurrency,
            @Value("${app.linkguard.queue.lease:2m}") String lease,
            @Value("${app.linkguard.worker.poll-delay:5s}") String pollDelay) {
        return new ScanWorker(jobs, processor, concurrency, DurationStyle.detectAndParse(lease),
                DurationStyle.detectAndParse(pollDelay), Duration.ofSeconds(10), metrics);
    }
}
