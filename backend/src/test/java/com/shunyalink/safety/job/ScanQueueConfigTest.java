package com.shunyalink.safety.job;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Nothing runs without a real stage; the worker runs only when asked to, and never in tests (ADR 0031). */
class ScanQueueConfigTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(ScanQueueConfig.class)
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
            .withBean(MeterRegistry.class, SimpleMeterRegistry::new);

    private static final ScanStage STAGE = target -> {
        throw new UnsupportedOperationException();
    };

    @Test
    void withoutTheProperty_theQueueAndProcessorExist_butNoWorkerRuns() {
        context.withBean(ScanStage.class, () -> STAGE).run(app -> {
            assertThat(app).hasSingleBean(ScanJobRepository.class).hasSingleBean(ScanJobProcessor.class);
            assertThat(app).doesNotHaveBean(ScanWorker.class);
        });
    }

    @Test
    void enabled_withAStage_runsAWorker() {
        context.withBean(ScanStage.class, () -> STAGE).withPropertyValues("app.linkguard.worker.enabled=true")
                .run(app -> assertThat(app).hasSingleBean(ScanWorker.class));
    }

    @Test
    void withoutAStage_startupFails_ratherThanRunningAPlaceholder() {
        context.withPropertyValues("app.linkguard.worker.enabled=true").run(app -> {
            assertThat(app).hasFailed();
            assertThat(app.getStartupFailure()).hasStackTraceContaining(ScanStage.class.getName());
        });
    }

    @Test
    void withSchedulingOff_asInTests_noWorkerRunsEvenIfEnabled() {
        context.withBean(ScanStage.class, () -> STAGE)
                .withPropertyValues("app.linkguard.worker.enabled=true", "app.scheduling.enabled=false")
                .run(app -> assertThat(app).doesNotHaveBean(ScanWorker.class));
    }
}
