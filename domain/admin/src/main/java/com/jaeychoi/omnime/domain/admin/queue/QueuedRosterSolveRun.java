package com.jaeychoi.omnime.domain.admin.queue;

import java.time.Instant;
import java.util.UUID;

/**
 * 근무표 계산 큐의 한 줄. 실패 글({@code failure})은 싣지 않는다 — 큐에 있는 줄은 아직 끝나지 않아 비어 있기도 하고, 예외 글을 품을 수 있다.
 *
 * @param kind {@code FULL}·{@code FILL}·{@code WHAT_IF}
 * @param status {@code QUEUED}·{@code RUNNING}
 * @param triggeredBy {@code OWNER}·{@code REQUESTS_CLOSED}·{@code ASK_ACCEPTED}
 * @param leaseUntil 도는 줄이면 그 워커가 쥔 기한
 * @param leaseExpired 도는 중인데 기한이 지났다(워커가 죽었을 수 있다)
 */
public record QueuedRosterSolveRun(
        UUID id,
        UUID rosterId,
        String kind,
        String status,
        String triggeredBy,
        Instant queuedAt,
        Instant startedAt,
        Instant leaseUntil,
        int attempts,
        int timeLimitSeconds,
        boolean leaseExpired) {}
