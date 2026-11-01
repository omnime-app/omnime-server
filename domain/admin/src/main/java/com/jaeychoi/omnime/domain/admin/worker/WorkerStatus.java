package com.jaeychoi.omnime.domain.admin.worker;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 워커 표의 한 줄. 이 서버가 아는 워커와 기록이 있는 워커를 합친 것이다. 비어 있는 칸은 {@code null}이다.
 *
 * @param intervalSeconds 정기 작업의 주기(초). 상주 워커·주기를 읽지 못한 작업은 {@code null}
 * @param recorded 기록이 한 번이라도 있는가. 아니면 콘솔이 "기록 시작 전"으로 둔다 — 값을 지어내지 않는다
 * @param running 이 서버에 지금 올라와 있는 워커인가. 이름이 바뀌었거나 없어진 워커의 옛 줄은 {@code false}
 * @param recentFailures 최근 7일의 실패(최근 것 먼저, 몇 개까지만)
 */
public record WorkerStatus(
        String name,
        WorkerKind kind,
        Long intervalSeconds,
        boolean recorded,
        boolean running,
        Instant startedAt,
        Instant finishedAt,
        WorkerOutcome outcome,
        Integer processed,
        String errorSummary,
        Instant heartbeatAt,
        Integer restartCount,
        String connectionState,
        Instant lastReadyAt,
        Instant lastResumedAt,
        Instant updatedAt,
        List<WorkerFailure> recentFailures) {

    static WorkerStatus notRecorded(KnownWorker worker) {
        return new WorkerStatus(
                worker.name(),
                worker.kind(),
                worker.interval().map(Duration::toSeconds).orElse(null),
                false,
                true,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of());
    }

    static WorkerStatus of(KnownWorker worker, WorkerRunRow row, boolean running, List<WorkerFailure> failures) {
        return new WorkerStatus(
                row.workerName(),
                row.kind(),
                worker == null
                        ? null
                        : worker.interval().map(Duration::toSeconds).orElse(null),
                true,
                running,
                row.startedAt(),
                row.finishedAt(),
                row.outcome(),
                row.processed(),
                row.errorSummary(),
                row.heartbeatAt(),
                row.restartCount(),
                row.connectionState(),
                row.lastReadyAt(),
                row.lastResumedAt(),
                row.updatedAt(),
                List.copyOf(failures));
    }
}
