package com.jaeychoi.omnime.app.api.worker.run;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.scheduling.ScheduledTasksObservabilityAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.jaeychoi.omnime.domain.admin.worker.KnownWorker;
import com.jaeychoi.omnime.domain.admin.worker.ResidentBeat;
import com.jaeychoi.omnime.domain.admin.worker.WorkerFailure;
import com.jaeychoi.omnime.domain.admin.worker.WorkerKind;
import com.jaeychoi.omnime.domain.admin.worker.WorkerOutcome;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRepository;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunResult;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRow;
import com.jaeychoi.omnime.domain.integration.message.stream.InboundStreamPhase;
import com.jaeychoi.omnime.domain.integration.message.stream.InboundStreamState;
import com.jaeychoi.omnime.domain.integration.message.stream.InboundStreamStatus;

/**
 * 부트가 실제로 처리기를 {@code @Scheduled}에 잇는가 — 우리가 손으로 잇지 않고 부트의 자동 설정(관측 등록부 + 스케줄 관측)에 기대므로, 그 연결이 끊기면
 * 워커 표가 조용히 빈다. 그 연결과 워커 목록(주기까지)을 함께 확인한다.
 */
class WorkerRunWiringTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ObservationAutoConfiguration.class,
                    TaskSchedulingAutoConfiguration.class,
                    ScheduledTasksObservabilityAutoConfiguration.class))
            .withPropertyValues("sample.interval=50ms")
            .withUserConfiguration(Wiring.class);

    @Test
    void everyScheduledRunReachesTheWorkerTable() {
        context.run(started -> {
            RecordingRuns runs = started.getBean(RecordingRuns.class);

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (runs.results.isEmpty() && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }

            assertThat(runs.results).isNotEmpty();
            WorkerRunResult first = runs.results.getFirst();
            assertThat(first.workerName()).isEqualTo("SampleScheduledWorker.tick");
            assertThat(first.outcome()).isEqualTo(WorkerOutcome.OK);
            assertThat(first.processed()).contains(7);
        });
    }

    @Test
    void listsScheduledWorkersWithTheirIntervalAndTheInboundStreams() {
        context.run(started -> {
            List<KnownWorker> known =
                    started.getBean(ScheduledWorkerCatalog.class).list();

            assertThat(known)
                    .contains(new KnownWorker(
                            "SampleScheduledWorker.tick", WorkerKind.SCHEDULED, Optional.of(Duration.ofMillis(50))))
                    .contains(new KnownWorker(
                            "SampleScheduledWorker.withDefault",
                            WorkerKind.SCHEDULED,
                            Optional.of(Duration.ofMinutes(10))))
                    .contains(new KnownWorker("InboundStream.sample", WorkerKind.RESIDENT, Optional.empty()));
        });
    }

    @Test
    void writesAnInboundStreamAsAResidentRowWithItsConnectionState() {
        context.run(started -> {
            List<ResidentBeat> beats =
                    started.getBean(ResidentHeartbeatWriter.class).beats();

            assertThat(beats)
                    .filteredOn(beat -> beat.workerName().equals("InboundStream.sample"))
                    .singleElement()
                    .satisfies(beat -> {
                        assertThat(beat.connectionState()).contains("CONNECTED");
                        assertThat(beat.heartbeatAt()).contains(Instant.parse("2026-11-01T00:00:30Z"));
                        assertThat(beat.lastReadyAt()).contains(Instant.parse("2026-11-01T00:00:00Z"));
                        assertThat(beat.restartCount()).isEqualTo(2);
                    });
        });
    }

    @Configuration
    @EnableScheduling
    static class Wiring {

        @Bean
        RecordingRuns recordingRuns() {
            return new RecordingRuns();
        }

        @Bean
        WorkerRunObservationHandler workerRunObservationHandler(ObjectProvider<WorkerRunRepository> runs) {
            return new WorkerRunObservationHandler(runs);
        }

        @Bean
        InboundStreamStatus sampleStream() {
            return new InboundStreamStatus() {
                @Override
                public String providerKey() {
                    return "sample";
                }

                @Override
                public InboundStreamState current() {
                    return new InboundStreamState(
                            InboundStreamPhase.CONNECTED,
                            Optional.of(Instant.parse("2026-10-31T23:59:00Z")),
                            Optional.of(Instant.parse("2026-11-01T00:00:00Z")),
                            Optional.empty(),
                            Optional.of(Instant.parse("2026-11-01T00:00:30Z")),
                            2);
                }
            };
        }

        @Bean
        ResidentHeartbeatWriter residentHeartbeatWriter(RecordingRuns runs, List<InboundStreamStatus> streams) {
            return new ResidentHeartbeatWriter(runs, streams);
        }

        @Bean
        ScheduledWorkerCatalog scheduledWorkerCatalog(
                ConfigurableListableBeanFactory beans, ResidentHeartbeatWriter residents) {
            return new ScheduledWorkerCatalog(beans, residents);
        }

        @Bean
        SampleScheduledWorker sampleScheduledWorker() {
            return new SampleScheduledWorker();
        }
    }

    static class SampleScheduledWorker {

        @Scheduled(fixedDelayString = "${sample.interval}")
        void tick() {
            WorkerRun.processed(7);
        }

        @Scheduled(fixedDelayString = "${sample.missing:10m}", initialDelay = 1, timeUnit = TimeUnit.HOURS)
        void withDefault() {}
    }

    static final class RecordingRuns implements WorkerRunRepository {

        private final List<WorkerRunResult> results = new CopyOnWriteArrayList<>();

        @Override
        public void record(WorkerRunResult result, Instant now) {
            results.add(result);
        }

        @Override
        public void beat(ResidentBeat beat, Instant now) {}

        @Override
        public List<WorkerRunRow> findAll() {
            return List.of();
        }

        @Override
        public List<WorkerFailure> recentFailures(int perWorker) {
            return List.of();
        }

        @Override
        public int deleteFailuresBefore(Instant threshold) {
            return 0;
        }
    }
}
