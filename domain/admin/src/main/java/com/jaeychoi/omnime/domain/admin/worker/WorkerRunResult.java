package com.jaeychoi.omnime.domain.admin.worker;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * 정기 작업 한 회차가 끝난 기록. 워커 이름마다 최신 한 줄로 덮어쓰고, 실패면 실패 이력에도 한 줄 남는다.
 *
 * @param processed 워커가 알린 처리 수. 알리지 않는 워커는 비어 있다
 * @param errorSummary {@link WorkerOutcome#FAILED}일 때만
 */
public record WorkerRunResult(
        String workerName,
        Instant startedAt,
        Instant finishedAt,
        WorkerOutcome outcome,
        Optional<Integer> processed,
        Optional<WorkerErrorSummary> errorSummary) {

    public WorkerRunResult {
        Objects.requireNonNull(workerName, "workerName");
        Objects.requireNonNull(startedAt, "startedAt");
        Objects.requireNonNull(finishedAt, "finishedAt");
        Objects.requireNonNull(outcome, "outcome");
        processed = processed == null ? Optional.empty() : processed;
        errorSummary = errorSummary == null ? Optional.empty() : errorSummary;
    }

    public boolean failed() {
        return outcome == WorkerOutcome.FAILED;
    }
}
