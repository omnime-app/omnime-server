package com.jaeychoi.omnime.domain.admin.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/** 아는 워커 전부에 줄이 서고, 기록이 없으면 빈 줄("기록 시작 전"), 지금은 없는 워커의 옛 줄은 뒤에 붙는다. */
class ListWorkerRunsTest {

    private static final Instant NOW = Instant.parse("2026-11-02T01:10:00Z");

    @Test
    void givesEveryKnownWorkerARowAndLeavesUnrecordedOnesEmpty() {
        List<KnownWorker> known = List.of(
                new KnownWorker("InterpretationWorker.loop", WorkerKind.RESIDENT, Optional.empty()),
                new KnownWorker(
                        "TeamLifecycleWorker.advance", WorkerKind.SCHEDULED, Optional.of(Duration.ofMinutes(5))),
                new KnownWorker("CalendarImportWorker.syncDueAccounts", WorkerKind.SCHEDULED, Optional.empty()));
        WorkerRunRow lifecycle = scheduled("TeamLifecycleWorker.advance", WorkerOutcome.FAILED);
        WorkerRunRow gone = scheduled("RetiredWorker.run", WorkerOutcome.OK);
        WorkerFailure failure = new WorkerFailure(
                "TeamLifecycleWorker.advance", NOW.minusSeconds(60), NOW.minusSeconds(59), "X: failed inside the run");

        WorkerBoard board =
                new ListWorkerRuns(() -> known, rows(List.of(gone, lifecycle), List.of(failure)), clock()).list();

        assertThat(board.readAt()).isEqualTo(NOW);
        assertThat(board.workers())
                .extracting(WorkerStatus::name)
                .containsExactly(
                        "CalendarImportWorker.syncDueAccounts",
                        "TeamLifecycleWorker.advance",
                        "InterpretationWorker.loop",
                        "RetiredWorker.run");
        WorkerStatus notYet = board.workers().getFirst();
        assertThat(notYet.recorded()).isFalse();
        assertThat(notYet.running()).isTrue();
        assertThat(notYet.outcome()).isNull();
        assertThat(notYet.finishedAt()).isNull();

        WorkerStatus recorded = board.workers().get(1);
        assertThat(recorded.recorded()).isTrue();
        assertThat(recorded.intervalSeconds()).isEqualTo(300L);
        assertThat(recorded.outcome()).isEqualTo(WorkerOutcome.FAILED);
        assertThat(recorded.recentFailures()).containsExactly(failure);

        assertThat(board.workers().get(2).recorded()).isFalse();
        WorkerStatus retired = board.workers().getLast();
        assertThat(retired.recorded()).isTrue();
        assertThat(retired.running()).isFalse();
    }

    @Test
    void summarizesAFailureByItsClassOnly() {
        WorkerErrorSummary summary =
                WorkerErrorSummary.caught(new IllegalStateException("user mail@example.com is gone"));

        assertThat(summary.text()).isEqualTo("IllegalStateException: failed inside the run");
    }

    private static WorkerRunRow scheduled(String name, WorkerOutcome outcome) {
        return new WorkerRunRow(
                name,
                WorkerKind.SCHEDULED,
                NOW.minusSeconds(10),
                NOW.minusSeconds(9),
                outcome,
                3,
                null,
                null,
                0,
                null,
                null,
                null,
                NOW.minusSeconds(9));
    }

    private static Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    private static WorkerRunRepository rows(List<WorkerRunRow> rows, List<WorkerFailure> failures) {
        return new WorkerRunRepository() {
            @Override
            public void record(WorkerRunResult result, Instant now) {}

            @Override
            public void beat(ResidentBeat beat, Instant now) {}

            @Override
            public List<WorkerRunRow> findAll() {
                return rows;
            }

            @Override
            public List<WorkerFailure> recentFailures(int perWorker) {
                return failures;
            }

            @Override
            public int deleteFailuresBefore(Instant threshold) {
                return 0;
            }
        };
    }
}
