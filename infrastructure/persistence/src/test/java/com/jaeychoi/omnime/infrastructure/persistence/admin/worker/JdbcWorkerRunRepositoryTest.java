package com.jaeychoi.omnime.infrastructure.persistence.admin.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.worker.ResidentBeat;
import com.jaeychoi.omnime.domain.admin.worker.WorkerErrorSummary;
import com.jaeychoi.omnime.domain.admin.worker.WorkerFailure;
import com.jaeychoi.omnime.domain.admin.worker.WorkerKind;
import com.jaeychoi.omnime.domain.admin.worker.WorkerOutcome;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunResult;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRow;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 워커 표 — 워커마다 최신 한 줄로 덮어쓰고, 실패만 이력에 쌓이며, 이력은 기간으로 지운다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcWorkerRunRepositoryTest {

    private static final Instant T0 = Instant.parse("2026-11-02T01:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcWorkerRunRepository runs;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM worker_runs");
        jdbc.update("DELETE FROM worker_run_failures");
        runs = new JdbcWorkerRunRepository(new NamedParameterJdbcTemplate(jdbc));
    }

    @Test
    void keepsOnlyTheLatestRunPerWorkerAndLogsFailuresBeside() {
        runs.record(failed("TeamLifecycleWorker.advance", T0), T0.plusSeconds(1));
        runs.record(ok("TeamLifecycleWorker.advance", T0.plusSeconds(60), 4), T0.plusSeconds(61));

        assertThat(runs.findAll()).singleElement().satisfies(row -> {
            assertThat(row.kind()).isEqualTo(WorkerKind.SCHEDULED);
            assertThat(row.outcome()).isEqualTo(WorkerOutcome.OK);
            assertThat(row.processed()).isEqualTo(4);
            assertThat(row.errorSummary()).isNull();
            assertThat(row.startedAt()).isEqualTo(T0.plusSeconds(60));
            assertThat(row.updatedAt()).isEqualTo(T0.plusSeconds(61));
        });
        assertThat(runs.recentFailures(3))
                .singleElement()
                .extracting(WorkerFailure::errorSummary)
                .isEqualTo("IllegalStateException: failed inside the run");
    }

    @Test
    void returnsOnlyTheMostRecentFailuresPerWorker() {
        for (int i = 0; i < 5; i++) {
            runs.record(failed("A.run", T0.plusSeconds(i * 10L)), T0);
        }
        runs.record(failed("B.run", T0), T0);

        List<WorkerFailure> recent = runs.recentFailures(3);

        assertThat(recent)
                .filteredOn(f -> f.workerName().equals("A.run"))
                .extracting(WorkerFailure::startedAt)
                .containsExactly(T0.plusSeconds(40), T0.plusSeconds(30), T0.plusSeconds(20));
        assertThat(recent).filteredOn(f -> f.workerName().equals("B.run")).hasSize(1);
    }

    @Test
    void forgetsFailuresOlderThanTheThreshold() {
        runs.record(failed("A.run", T0), T0);
        runs.record(failed("A.run", T0.plusSeconds(3600)), T0);

        int deleted = runs.deleteFailuresBefore(T0.plusSeconds(1800));

        assertThat(deleted).isEqualTo(1);
        assertThat(runs.recentFailures(3)).hasSize(1);
    }

    @Test
    void overwritesAResidentHeartbeatWithItsConnectionState() {
        runs.beat(ResidentBeat.loop("InterpretationWorker.loop", T0, T0.plusSeconds(5), 0), T0.plusSeconds(30));
        runs.beat(ResidentBeat.loop("InterpretationWorker.loop", T0, T0.plusSeconds(55), 1), T0.plusSeconds(60));
        runs.beat(
                new ResidentBeat(
                        "InboundStream.discord",
                        Optional.of(T0),
                        Optional.empty(),
                        3,
                        Optional.of("RECONNECTING"),
                        Optional.of(T0.plusSeconds(1)),
                        Optional.empty()),
                T0.plusSeconds(60));

        List<WorkerRunRow> rows = runs.findAll();

        assertThat(rows)
                .extracting(WorkerRunRow::workerName)
                .containsExactly("InboundStream.discord", "InterpretationWorker.loop");
        assertThat(rows.get(1)).satisfies(row -> {
            assertThat(row.kind()).isEqualTo(WorkerKind.RESIDENT);
            assertThat(row.heartbeatAt()).isEqualTo(T0.plusSeconds(55));
            assertThat(row.restartCount()).isEqualTo(1);
            assertThat(row.outcome()).isNull();
        });
        assertThat(rows.get(0)).satisfies(row -> {
            assertThat(row.connectionState()).isEqualTo("RECONNECTING");
            assertThat(row.lastReadyAt()).isEqualTo(T0.plusSeconds(1));
            assertThat(row.lastResumedAt()).isNull();
            assertThat(row.heartbeatAt()).isNull();
        });
        assertThat(runs.recentFailures(3)).isEmpty();
    }

    private static WorkerRunResult ok(String name, Instant startedAt, int processed) {
        return new WorkerRunResult(
                name, startedAt, startedAt.plusMillis(400), WorkerOutcome.OK, Optional.of(processed), Optional.empty());
    }

    private static WorkerRunResult failed(String name, Instant startedAt) {
        return new WorkerRunResult(
                name,
                startedAt,
                startedAt.plusMillis(400),
                WorkerOutcome.FAILED,
                Optional.empty(),
                Optional.of(WorkerErrorSummary.caught(new IllegalStateException("secret"))));
    }
}
