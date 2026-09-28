package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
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
 *   <li>시도 한도를 넘겼거나 <b>허용한 시간을 넘겼다</b> → {@code FAILED}로 고정한다. 되살리기와
 *       고정을 한 곳에 두지 않으면 죽은 워커가 남긴 잡이 영원히 오간다
 * </ul>
 *
 * <p><b>고정한 잡은 반드시 알린다.</b> 이 경로로 죽은 잡은 사건이 나가지 않아서, 화면이 "분석 중"에
 * 멈춘 채 사용자가 직접 새로고침하기 전까지 끝났다는 사실조차 닿지 않았다. 실패를 적어 두고 말하지
 * 않는 것은 실패를 감추는 것과 같다.
 *
 * <p><b>시간 예산은 시도 횟수와 별개다.</b> 사용자가 기다리는 것은 시도가 아니라 시간이다 —
 * 5분 타임아웃을 세 번 재시도하면 사용자는 15분을 아무 소식 없이 기다린다. {@code jobDeadline}은
 * 잡이 만들어진 순간부터 재는 총 예산이고, 그 안에서는 몇 번을 다시 시도하든 자유다.
 *
 * <p><b>AI 대화의 기다리는 묶음도 여기서 되찾는다.</b> 고정한 대화 요청 뒤에 기다리던 묶음을 올리고, 앞에서 도는 것 없이
 * 기다리기만 하는 묶음을 올린다({@link PromoteWaitingBundle}). 기다리는 묶음 자체는 큐에 실리지 않았으므로 되살리거나 고정할
 * 대상이 아니다 — 시간 예산도 올라선 뒤부터 잰다.
 *
 * <p><b>부팅 복구를 따로 만들지 않는다.</b> 이 서버는 간헐적으로 뜨고, 뜬 직후의 상태는 "오래 그대로
 * 남아 있는 잡이 많은 상태"와 정확히 같다 — 스윕이 곧 부팅 복구다.
 */
@RequiredArgsConstructor
public class SweepInterpretationJobs {

    private final InterpretationJobRepository jobs;
    private final InterpretationJobQueue queue;
    private final InterpretationEventPublisher events;
    private final Duration pendingTimeout;
    private final Duration runningTimeout;
    private final Duration jobDeadline;
    private final int maxAttempts;
    private final int batchSize;
    private final Clock clock;
    /** 끝난 대화 요청 뒤에 기다리던 묶음을 올려 보낸다. */
    private final PromoteWaitingBundle promoteWaiting;

    /** 되살리거나 올려 보낸 잡 수를 돌려준다. 워커가 로그로 남긴다. */
    public int sweep() {
        Instant now = clock.instant();

        // 더 돌릴 수 없는 잡을 먼저 고정한다. 뒤로 미루면 이번 회차에 다시 큐로 나간다.
        // 예산을 넘긴 잡은 남은 시도 횟수가 있어도 여기서 끝낸다 — 몇 번을 더 할 수 있는지는 서버
        // 사정이고, 사용자가 겪는 것은 지나간 시간뿐이다.
        List<InterpretationJob> failed = new ArrayList<>(jobs.failExhausted(maxAttempts, now, batchSize));
        failed.addAll(jobs.failExpired(now.minus(jobDeadline), now, batchSize));
        failed.forEach(this::announce);

        List<UUID> abandoned = jobs.findStaleRunning(now.minus(runningTimeout), batchSize);
        abandoned.forEach(id -> jobs.release(id, "worker did not finish within " + runningTimeout));

        int requeued = 0;
        for (UUID id : jobs.findStalePending(now.minus(pendingTimeout), batchSize)) {
            queue.enqueue(id);
            requeued++;
        }

        // 고정한 대화 요청 뒤에 기다리던 묶음을 올린다. 그다음 기다리는 묶음만 남은 사람을 훑는다 — 워커가 끝을 적고 올려
        // 보내기 전에 죽었으면 그 묶음은 아무도 부르지 않아 영원히 기다린다. 앞의 것은 이미 고른 것이라 뒤의 훑기가 다시
        // 찾지 않는다(방금 올린 묶음이 앞에서 돈다).
        for (InterpretationJob job : failed) {
            if (job.conversational()) {
                requeued += promoteWaiting.promote(job.userId()).isPresent() ? 1 : 0;
            }
        }
        for (UUID userId : jobs.findUserIdsWithIdleWaiting(batchSize)) {
            requeued += promoteWaiting.promote(userId).isPresent() ? 1 : 0;
        }
        return requeued;
    }

    /**
     * 끝났다는 사실만 알린다. 결과 id를 싣지 않는 이유는 실패한 잡에 가리킬 해석이 없기 때문이고,
     * 화면은 이 신호를 받아 목록을 다시 읽으면서 바뀐 상태를 함께 가져간다.
     */
    private void announce(InterpretationJob job) {
        events.publish(new InterpretationEvent(
                InterpretationEventType.INTERPRETATION_COMPLETED, job.userId(), job.id(), null));
    }
}
