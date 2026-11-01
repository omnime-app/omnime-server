package com.jaeychoi.omnime.app.api.worker.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.worker.WorkerErrorSummary;
import com.jaeychoi.omnime.domain.admin.worker.WorkerOutcome;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunResult;

/** 회차 하나가 워커 표에 어떻게 남는가 — 워커가 알린 것, 밖으로 나온 예외, 기록이 실패할 때. */
class WorkerRunObservationHandlerTest {

    private final ObservedWorkerRuns runs = new ObservedWorkerRuns();
    private final SampleWorker worker = new SampleWorker();

    @Test
    void recordsAQuietRunAsOkWithoutAProcessedCount() {
        runs.run(worker, "quiet");

        WorkerRunResult run = runs.last();
        assertThat(run.workerName()).isEqualTo("SampleWorker.quiet");
        assertThat(run.outcome()).isEqualTo(WorkerOutcome.OK);
        assertThat(run.processed()).isEmpty();
        assertThat(run.errorSummary()).isEmpty();
        assertThat(run.finishedAt()).isAfterOrEqualTo(run.startedAt());
    }

    @Test
    void addsUpWhatTheWorkerSaysItProcessed() {
        runs.run(worker, "twoSteps");

        assertThat(runs.last().processed()).contains(5);
    }

    @Test
    void recordsAFailureTheWorkerSwallowedWithoutTheExceptionMessage() {
        runs.run(worker, "swallows");

        WorkerRunResult run = runs.last();
        assertThat(run.outcome()).isEqualTo(WorkerOutcome.FAILED);
        assertThat(run.processed()).contains(1);
        assertThat(run.errorSummary())
                .map(WorkerErrorSummary::text)
                .contains("IllegalStateException: failed inside the run");
        assertThat(run.errorSummary().get().text()).doesNotContain("secret@example.com");
    }

    @Test
    void recordsAnExceptionThatEscapedTheRunAndStillLetsItEscape() {
        assertThatThrownBy(() -> runs.run(worker, "escapes")).isInstanceOf(IllegalArgumentException.class);

        WorkerRunResult run = runs.last();
        assertThat(run.outcome()).isEqualTo(WorkerOutcome.FAILED);
        assertThat(run.errorSummary())
                .map(WorkerErrorSummary::text)
                .contains("IllegalArgumentException: escaped the run");
    }

    @Test
    void recordsALockSkip() {
        runs.run(worker, "lockHeld");

        assertThat(runs.last().outcome()).isEqualTo(WorkerOutcome.SKIPPED_LOCK);
    }

    @Test
    void aFailedWriteNeverFailsTheWorker() {
        runs.failWritesWith(new IllegalStateException("database is down"));

        runs.run(worker, "twoSteps");

        assertThat(worker.ran).isEqualTo(1);
        assertThat(runs.recorded()).isEmpty();
    }

    @Test
    void doesNotCarryWhatOneRunReportedIntoTheNext() {
        runs.run(worker, "swallows");
        runs.run(worker, "quiet");

        assertThat(runs.last().outcome()).isEqualTo(WorkerOutcome.OK);
        assertThat(runs.last().processed()).isEmpty();
    }

    @Test
    void reportingOutsideARunDoesNothing() {
        WorkerRun.processed(3);
        WorkerRun.failed(new IllegalStateException());
        WorkerRun.skippedLock();

        runs.run(worker, "quiet");

        assertThat(runs.last().outcome()).isEqualTo(WorkerOutcome.OK);
        assertThat(runs.last().processed()).isEqualTo(Optional.empty());
    }

    static final class SampleWorker {

        private int ran;

        void quiet() {}

        void twoSteps() {
            ran++;
            WorkerRun.processed(2);
            WorkerRun.processed(3);
        }

        void swallows() {
            WorkerRun.processed(1);
            try {
                throw new IllegalStateException("user secret@example.com was not found");
            } catch (IllegalStateException failure) {
                WorkerRun.failed(failure);
            }
        }

        void escapes() {
            throw new IllegalArgumentException("boom");
        }

        void lockHeld() {
            WorkerRun.skippedLock();
        }
    }
}
