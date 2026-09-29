package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;

/**
 * AI 대화에서 기다리던 묶음을 올려 보낸다 — 앞의 대화 요청이 끝났으면 <b>가장 먼저 줄에 선</b> 묶음을 {@code PENDING}으로 올리고
 * 커밋 뒤에 큐에 싣는다.
 *
 * <p>부르는 자리는 대화 요청이 끝나는 곳 전부다: 워커가 결과를 적은 뒤({@code DONE}·{@code NO_SCHEDULE}), 마지막 시도가 실패한
 * 뒤({@code FAILED}), 스윕이 시도 한도·시간 예산으로 고정한 뒤. 스윕은 그와 별개로 <b>기다리는 묶음만 남은 사람</b>도 훑는다
 * — 끝을 적고 여기를 부르기 전에 워커가 죽으면 묶음이 영원히 기다리기 때문이다. 여러 자리가 겹쳐 불러도 괜찮다. 앞에서 도는
 * 대화 요청이 있으면 아무것도 하지 않으므로 두 번째 부름은 방금 올린 묶음을 보고 멈춘다.
 *
 * <p><b>한도 잠금 안에서 한다</b>({@link InterpretationJobRepository#withQuotaLock}). 새 말을 묶음에 붙이는 보내기가 같은 잠금을
 * 잡으므로, 둘이 겹쳐도 말은 올라가기 전의 묶음에 붙거나(함께 읽힌다) 올라간 뒤의 새 묶음으로 간다(다음에 읽힌다). 올라간
 * 묶음에 붙어 읽히지 않고 사라지는 일이 없다.
 *
 * <p>사건은 내지 않는다. 앱은 묶음의 잡을 {@code GET /v1/interpretation-jobs/{id}}로 되묻고 있고, 올라간 묶음이 끝나면 여느
 * 요청처럼 완료 사건이 나간다.
 */
@RequiredArgsConstructor
public class PromoteWaitingBundle {

    private final InterpretationJobRepository jobs;
    private final InterpretationJobQueue queue;
    private final AfterCommit afterCommit;
    private final Clock clock;

    /** 올려 보낸 묶음. 앞에서 도는 대화 요청이 있거나 기다리는 묶음이 없으면 빈 값이다. */
    public Optional<InterpretationJob> promote(UUID userId) {
        return jobs.withQuotaLock(userId, () -> {
            if (jobs.hasConversationInFlight(userId)) {
                return Optional.empty();
            }
            Optional<InterpretationJob> oldest =
                    jobs.findWaiting(userId).stream().findFirst();
            if (oldest.isEmpty() || !jobs.promote(oldest.get().id(), clock.instant())) {
                return Optional.empty();
            }
            UUID promoted = oldest.get().id();
            // 커밋 뒤에 싣는다. 먼저 실으면 워커가 아직 WAITING인 잡을 꺼내 선점하지 못하고 버린다.
            afterCommit.run(() -> queue.enqueue(promoted));
            return jobs.findById(promoted);
        });
    }
}
