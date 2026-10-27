package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationAnswer;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendProposalCategories;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 잡 하나를 실제로 해석한다. 워커가 큐에서 꺼낸 id마다 이것을 부른다.
 *
 * <p>가장 먼저 하는 일은 <b>선점</b>이다. {@code PENDING}인 잡만 {@code RUNNING}으로 옮길 수 있고,
 * 옮기지 못했으면 남이 이미 가져간 것이므로 조용히 끝낸다. 큐가 같은 잡을 두 번 줘도, 워커가 여러
 * 대여도, 복구 스윕이 이미 큐에 있는 잡을 다시 실어도 해석은 한 번만 일어난다.
 *
 * <p>결과는 셋으로 갈린다.
 *
 * <ul>
 *   <li>제안이 하나라도 남았거나 에이전트가 말로 답했다 → {@code DONE}
 *   <li>입력에 일정이 없었다 → {@code NO_SCHEDULE}. <b>재시도하지 않는다</b> — 잡담 메시지는 실패가
 *       아니고, 다시 돌려도 같은 답이 나온다
 *   <li>그 밖의 실패 → 한도 전이면 {@code PENDING}으로 되돌려 다시 싣고, 한도에 닿았으면
 *       {@code FAILED}
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class RunInterpretationJob {

    private final InterpretationJobRepository jobs;
    private final InterpretationJobQueue queue;
    private final InterpretationEventPublisher events;
    private final SupersedeRetriedProposals supersedeRetried;
    private final int maxAttempts;
    private final Clock clock;
    /** 대화 요청이 끝나면 그동안 모인 묶음을 올려 보낸다. */
    private final PromoteWaitingBundle promoteWaiting;
    /** 새 일정 제안마다 사용자 종류를 한 번 골라 적어 둔다. 사건을 내기 전에 — 앱이 카드를 그릴 때 이미 적혀 있게. */
    private final RecommendProposalCategories categoryRecommendations;
    /** 요청은 모두 에이전트가 답한다 — AI 대화·분석·메신저 묶음. */
    private final AssistantTurns assistantTurns;
    /** 에이전트의 말 답. */
    private final JobAnswers jobAnswers;

    public void run(UUID jobId) {
        if (!jobs.claim(jobId, clock.instant())) {
            return;
        }
        InterpretationJob job = jobs.findById(jobId).orElseThrow(() -> new InterpretationJobNotFoundException(jobId));

        try {
            InterpretationAnswer answer = produce(job);
            recommendCategories(job, answer);
            if (answer.proposals().isEmpty() && answer.saidText().isEmpty()) {
                throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
            }
            // 말 답도 잡을 끝내기 전에 남긴다 — 끝났다는 알림을 받은 앱이 다시 읽을 때 있어야 한다.
            answer.saidText().ifPresent(said -> jobAnswers.save(jobId, said));
            // 잡은 결과 하나만 가리킬 수 있다(interpretation_id는 컬럼 하나다). 나머지는 제안마다 나가는
            // 사건과 인박스 목록으로 닿는다 — 같은 입력에서 나온 것들은 묶음 id를 공유한다. 말로만 답했으면 비어 있다.
            UUID first = answer.firstProposalId().orElse(null);
            if (!jobs.finishDone(jobId, first, clock.instant())) {
                // 0행이면 이 잡은 이미 다른 곳에서 끝나 있었다 -- 스윕이 예산 초과로 고정한 경우가
                // 그것이다. **제안은 이미 저장돼 인박스에 보이므로 없던 일이 되지는 않지만**, 기록은
                // 실패로 남는다. 조용히 지나가지 않게 남긴다.
                log.warn("interpretation job {} was already finished elsewhere; result kept in the inbox", jobId);
            }
            // 결과가 나온 지금에서야 원본의 옛 답을 거둔다. 빈손으로 끝나는 경로에서는 이 줄을
            // 지나지 않으므로 원본이 인박스에 그대로 남는다.
            supersedeRetried.supersede(job);
            publish(job, InterpretationEventType.INTERPRETATION_COMPLETED, first);
            answer.proposals().forEach(proposal -> publish(job, outcomeOf(proposal), proposal.id()));
            promoteNext(job);
        } catch (NoScheduleFoundException noSchedule) {
            // 왜 빈손이었는지를 함께 적는다. 이 자리를 지나면 원인을 다시 알아낼 방법이 없고, 사용자
            // 안내는 그 값으로 갈린다 — "일정 얘기가 아니었어요"와 "언제인지 알려주세요"는 다른 말이다.
            jobs.finishNoSchedule(jobId, noSchedule.reason(), clock.instant());
            publish(job, InterpretationEventType.INTERPRETATION_COMPLETED, null);
            promoteNext(job);
        } catch (VirtualMachineError fatal) {
            // 힙이나 스택이 무너진 상태에서 잡을 정리하려 드는 것은 의미가 없다. 워커 루프가 이 하나만
            // 예외로 두고 멈추므로 여기서도 그대로 올린다.
            throw fatal;
        } catch (Throwable failure) {
            // 워커 한 대가 잡 하나 때문에 멈추면 뒤에 쌓인 모든 사용자의 해석이 함께 멈춘다. 실패는
            // 잡에 적어 두고 재시도로 처리한다 — 원인은 last_error가 보존한다.
            //
            // **RuntimeException만 잡으면 Error가 이 자리를 그냥 지나간다.** 그러면 잡은 RUNNING인 채
            // 남고 사유도 비어, 스윕이 되찾을 때까지 사용자는 아무 소식도 받지 못한다. 실제로
            // 그렇게 15분을 기다린 잡이 있었다 — 실행 중인 JVM 아래에서 클래스가 바뀌어
            // 링크 오류가 났고, 그것은 Exception이 아니다.
            retryOrFail(job, failure);
        }
    }

    /** 추천은 덤이다 — 실패해도 잡은 그대로 끝난다. */
    private void recommendCategories(InterpretationJob job, InterpretationAnswer answer) {
        boolean automatic = job.source() != null
                && !InterpretationSource.userSubmittedValues()
                        .contains(job.source().value());
        try {
            categoryRecommendations.recommendFor(job.userId(), answer.proposals(), automatic);
        } catch (RuntimeException failed) {
            log.warn("category recommendations failed for job {}: {}", job.id(), failed.toString());
        }
    }

    /**
     * 이 잡이 낳을 답. 에이전트가 맡지 않는 요청은 모임에 붙지 않은 옛 연동의 방 글뿐이다(2026-10-05 뒤로는 연동이 모두 모임에 붙는다) —
     * 일정 얘기로 보지 않고 끝낸다.
     */
    private InterpretationAnswer produce(InterpretationJob job) {
        return assistantTurns
                .answer(job)
                .orElseThrow(() -> new NoScheduleFoundException(InterpretationFailureReason.NOT_SCHEDULE_TALK));
    }

    private void retryOrFail(InterpretationJob job, Throwable failure) {
        String reason = failure.getClass().getSimpleName() + ": " + failure.getMessage();
        if (job.attempts() >= maxAttempts) {
            jobs.finishFailed(job.id(), InterpretationFailureReason.PROVIDER_FAILED, reason, clock.instant());
            publish(job, InterpretationEventType.INTERPRETATION_COMPLETED, null);
            promoteNext(job);
            return;
        }
        if (jobs.release(job.id(), reason)) {
            queue.enqueue(job.id());
        }
    }

    /**
     * 대화 요청이 끝났으면 그동안 모인 묶음을 올려 보낸다. 끝을 적었는지(0행이면 스윕이 먼저 끝냈다)와 무관하게 부른다 — 여러
     * 번 불러도 앞에서 도는 것이 있으면 멈추므로 겹쳐도 괜찮다.
     *
     * <p><b>여기서 실패해도 잡은 이미 끝났다.</b> 올려 보내기가 죽었다고 이 잡을 재시도로 돌리면 끝난 해석을 다시 부른다. 남기고
     * 넘어가면 복구 스윕이 기다리는 묶음만 남은 사람을 찾아 올린다.
     */
    private void promoteNext(InterpretationJob job) {
        if (!job.conversational()) {
            return;
        }
        try {
            promoteWaiting.promote(job.userId());
        } catch (RuntimeException unavailable) {
            log.warn(
                    "waiting bundle promotion after job {} deferred to the sweep: {}",
                    job.id(),
                    unavailable.toString());
        }
    }

    private static InterpretationEventType outcomeOf(ScheduleProposal proposal) {
        return proposal.status() == ProposalStatus.ACCEPTED
                ? InterpretationEventType.SCHEDULE_CONFIRMED
                : InterpretationEventType.PROPOSAL_CREATED;
    }

    private void publish(InterpretationJob job, InterpretationEventType type, UUID interpretationId) {
        events.publish(new InterpretationEvent(type, job.userId(), job.id(), interpretationId));
    }
}
