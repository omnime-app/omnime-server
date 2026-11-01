package com.jaeychoi.omnime.domain.admin.worker;

import java.time.Instant;

/**
 * 지금 표의 한 줄 그대로. 비어 있는 칸은 {@code null}이다 — 콘솔 응답으로 나가는 모양이라 빈 칸을 빈 칸으로 둔다.
 *
 * @param outcome 정기 작업만
 * @param heartbeatAt 상주 워커만
 */
public record WorkerRunRow(
        String workerName,
        WorkerKind kind,
        Instant startedAt,
        Instant finishedAt,
        WorkerOutcome outcome,
        Integer processed,
        String errorSummary,
        Instant heartbeatAt,
        int restartCount,
        String connectionState,
        Instant lastReadyAt,
        Instant lastResumedAt,
        Instant updatedAt) {}
