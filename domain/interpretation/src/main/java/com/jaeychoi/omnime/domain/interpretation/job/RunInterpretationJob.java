package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.ai.SuggestScheduleSteps;
import com.jaeychoi.omnime.domain.interpretation.ai.split.AnalyzeSchedule;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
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
 *   <li>제안이 하나라도 남았다 → {@code DONE}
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
    private final InterpretationImageResolver images;
    private final InterpretationMessageOriginLookup messageOrigins;
    private final ScheduleInterpretationService interpretation;
    private final SuggestScheduleSteps suggestSteps;
    private final InterpretationEventPublisher events;
    private final SupersedeRetriedProposals supersedeRetried;
    private final int maxAttempts;
    private final Clock clock;
    /** 일정 하나 분석({@code ANALYZE}). 분석을 모르는 조립(시험)에서는 비어 있고, 그런 잡은 오지 않는다. */
    private final AnalyzeSchedule analyzeSchedule;

    /** 분석이 생기기 전의 모양. */
    public RunInterpretationJob(
            InterpretationJobRepository jobs,
            InterpretationJobQueue queue,
            InterpretationImageResolver images,
            InterpretationMessageOriginLookup messageOrigins,
            ScheduleInterpretationService interpretation,
            SuggestScheduleSteps suggestSteps,
            InterpretationEventPublisher events,
            SupersedeRetriedProposals supersedeRetried,
            int maxAttempts,
            Clock clock) {
        this(
                jobs,
                queue,
                images,
                messageOrigins,
                interpretation,
                suggestSteps,
                events,
                supersedeRetried,
                maxAttempts,
                clock,
                null);
    }

    public void run(UUID jobId) {
        if (!jobs.claim(jobId, clock.instant())) {
            return;
        }
        InterpretationJob job = jobs.findById(jobId).orElseThrow(() -> new InterpretationJobNotFoundException(jobId));

        try {
            List<ScheduleProposal> created = produce(job);
            // 잡은 결과 하나만 가리킬 수 있다(interpretation_id는 컬럼 하나다). 나머지는 제안마다 나가는
            // 사건과 인박스 목록으로 닿는다 — 같은 입력에서 나온 것들은 묶음 id를 공유한다.
            UUID first = created.getFirst().id();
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
            created.forEach(proposal -> publish(job, outcomeOf(proposal), proposal.id()));
        } catch (NoScheduleFoundException noSchedule) {
            // 왜 빈손이었는지를 함께 적는다. 이 자리를 지나면 원인을 다시 알아낼 방법이 없고, 사용자
            // 안내는 그 값으로 갈린다 — "일정 얘기가 아니었어요"와 "언제인지 알려주세요"는 다른 말이다.
            jobs.finishNoSchedule(jobId, noSchedule.reason(), clock.instant());
            publish(job, InterpretationEventType.INTERPRETATION_COMPLETED, null);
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

    /**
     * 이 잡이 <b>어느 연동의 어느 방</b>에서 왔는지. <b>못 풀어도 해석은 그대로 간다</b> — 방은
     * 대상 판정을 좁히는 가산점이고, 연동은 자동화 설정을 고르는 키다. 둘 다 없으면 방을 모르는
     * 채로 찾고 제공자 단위 설정을 쓴다.
     *
     * <p>조회가 죽어도 마찬가지다. 이것 하나 때문에 잡이 실패해 재시도로 넘어가면, 같은 입력을
     * 한도까지 다시 해석하면서 AI 비용만 쓴다.
     */
    /**
     * 이 잡이 낳을 제안. <b>여기가 목적이 갈리는 유일한 자리다</b> — 앞의 선점도, 뒤의 마무리·사건·
     * 재시도도 둘이 같다. 다른 것은 어떤 지시문으로 부르느냐뿐이다.
     */
    private List<ScheduleProposal> produce(InterpretationJob job) {
        if (job.purpose() == InterpretationPurpose.SPLIT_STEPS) {
            return List.of(suggestSteps.suggest(job.userId(), job.targetScheduleId(), job.inputText()));
        }
        if (job.purpose() == InterpretationPurpose.ANALYZE) {
            if (analyzeSchedule == null) {
                throw new IllegalStateException("schedule analysis is not wired");
            }
            return analyzeSchedule.analyze(job.userId(), job.targetScheduleId(), job.inputText(), job.createdAt());
        }
        InterpretationMessageOrigin messageOrigin = originOf(job);
        return interpretation.interpret(
                job.userId(),
                job.inputText(),
                // 메모는 저마다 적은 때를 기준으로 읽는다. 아래의 말한 때는 직접 보낸 글의 것이다.
                job.inputMemos(),
                images.resolve(job.userId(), job.inputObjectKeys()),
                job.source(),
                messageOrigin.room(),
                messageOrigin.connectionId(),
                job.acceptsStepEdits(),
                job.acceptsRenames(),
                saidAt(job, messageOrigin));
    }

    /**
     * 입력 속 상대 날짜("내일")를 푸는 기준 시각 — <b>말한 때</b>다. 메신저 메시지는 방에 올라온 시각, 사용자가 보낸 요청은
     * 보낸 시각(잡이 만들어진 때)이다. 해석이 도는 때로 풀면, 보관했다 다음 달에 다시 보낸 요청이나 큐가 밀린 메시지의
     * "내일"이 엉뚱한 날이 된다. 보관함에서 다시 보내도 잡이 만들어진 때는 처음 보낸 때 그대로다.
     */
    private static Instant saidAt(InterpretationJob job, InterpretationMessageOrigin messageOrigin) {
        return messageOrigin.occurredAt() != null ? messageOrigin.occurredAt() : job.createdAt();
    }

    private InterpretationMessageOrigin originOf(InterpretationJob job) {
        InterpretationMessageOrigin unknown = new InterpretationMessageOrigin(null, null, null);
        if (job.sourceMessageId() == null) {
            return unknown;
        }
        try {
            return messageOrigins.originOf(job.sourceMessageId()).orElse(unknown);
        } catch (RuntimeException unavailable) {
            log.warn("interpretation message origin lookup skipped: {}", unavailable.toString());
            return unknown;
        }
    }

    private void retryOrFail(InterpretationJob job, Throwable failure) {
        String reason = failure.getClass().getSimpleName() + ": " + failure.getMessage();
        if (job.attempts() >= maxAttempts) {
            jobs.finishFailed(job.id(), InterpretationFailureReason.PROVIDER_FAILED, reason, clock.instant());
            publish(job, InterpretationEventType.INTERPRETATION_COMPLETED, null);
            return;
        }
        if (jobs.release(job.id(), reason)) {
            queue.enqueue(job.id());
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
