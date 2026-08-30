package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 큐와 워커가 잃어버린 잡을 되찾는다. 진실은 {@code status}이므로 Redis가 통째로 사라져도 여기서
 * 전부 복구된다.
 *
 * <ul>
 *   <li>{@code PENDING}인 채로 오래 남아 있다 → 큐에서 유실됐다. 다시 싣는다
 *   <li>{@code RUNNING}인 채로 오래 남아 있다 → 그 잡을 들고 있던 워커가 죽었다. {@code PENDING}으로
 *       되돌린다
 *   <li>시도 한도를 넘겼다 → {@code FAILED}로 고정한다. 되살리기와 고정을 한 곳에 두지 않으면 죽은
 *       워커가 남긴 잡이 영원히 오간다
 * </ul>
 *
 * <p><b>부팅 복구를 따로 만들지 않는다.</b> 이 서버는 간헐적으로 뜨고, 뜬 직후의 상태는 "오래 그대로
 * 남아 있는 잡이 많은 상태"와 정확히 같다 — 스윕이 곧 부팅 복구다.
 */
@RequiredArgsConstructor
public class SweepInterpretationJobs {

    private final InterpretationJobRepository jobs;
    private final InterpretationJobQueue queue;
    private final Duration pendingTimeout;
    private final Duration runningTimeout;
    private final int maxAttempts;
    private final int batchSize;
    private final Clock clock;

    /** 되살린 잡 수를 돌려준다. 워커가 로그로 남긴다. */
    public int sweep() {
        Instant now = clock.instant();

        // 한도를 넘긴 잡을 먼저 고정한다. 뒤로 미루면 이번 회차에 다시 큐로 나간다.
        jobs.failExhausted(maxAttempts, now);

        List<UUID> abandoned = jobs.findStaleRunning(now.minus(runningTimeout), batchSize);
        abandoned.forEach(id -> jobs.release(id, "worker did not finish within " + runningTimeout));

        int requeued = 0;
        for (UUID id : jobs.findStalePending(now.minus(pendingTimeout), batchSize)) {
            queue.enqueue(id);
            requeued++;
        }
        return requeued;
    }
}
