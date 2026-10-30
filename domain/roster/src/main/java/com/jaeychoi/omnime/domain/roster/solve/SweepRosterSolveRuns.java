package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 잃어버린 계산을 되찾는다(설계 5절 "잡 흐름" ⑤). 부팅 복구를 따로 두지 않는다 — 뜬 직후의 상태가 곧 "오래 그대로인 계산이 많은 상태"다.
 *
 * <ul>
 *   <li>대기인 채 {@code requeueAfter}가 지난 계산 — 커밋 뒤 내보내기가 사라졌을 수 있다. 실은 때를 지금으로 바꾼 쪽만 다시 싣는다.
 *   <li>임차가 지난 RUNNING — 그 워커는 죽었다. 집은 횟수가 남았으면 QUEUED로 되돌려 다시 싣고, 다 썼으면 실패로 닫는다.
 * </ul>
 *
 * 여러 대가 함께 돌아도 안전하다 — 되돌리기는 조건부이고, 같은 id가 두 번 실려도 집기는 하나만 이긴다.
 */
@Slf4j
@RequiredArgsConstructor
public class SweepRosterSolveRuns {

    private static final int BATCH = 100;

    private final RosterSolveRuns runs;
    private final RosterSolveQueue queue;
    private final RosterSolveSettings settings;
    private final Clock clock;

    /** @return 다시 실은 수 */
    public int sweep() {
        Instant now = clock.instant();
        int requeued = 0;
        for (UUID runId : runs.staleQueued(now.minus(settings.requeueAfter()), BATCH)) {
            if (runs.touchQueued(runId, now)) {
                queue.enqueue(runId);
                requeued++;
            }
        }
        for (RosterSolveRun run : runs.expiredRunning(now, BATCH)) {
            if (run.attempts() >= settings.maxAttempts()) {
                if (runs.fail(run.id(), RunRosterSolve.UNAVAILABLE, now)) {
                    log.warn("roster solve run {} failed after {} attempts", run.id(), run.attempts());
                }
                continue;
            }
            if (runs.requeue(run.id(), now)) {
                queue.enqueue(run.id());
                requeued++;
            }
        }
        return requeued;
    }
}
