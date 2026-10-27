package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.AskedTeams;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationAnswer;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.ai.SentMessage;
import com.jaeychoi.omnime.domain.interpretation.ai.TeamRoute;
import com.jaeychoi.omnime.domain.interpretation.ai.split.AnalyzeSchedule;
import com.jaeychoi.omnime.domain.interpretation.earlier.BuildEarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversationRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendProposalCategories;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewRepository;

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
 *   <li>제안이 하나라도 남았거나, 달력에 물은 말에 답했거나, 대화에서 대기 카드를 닫았다 → {@code DONE}. 보기의 답은 맞은 일정이
 *       없어도 답이다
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
    private final ScheduleInterpretationService interpretation;
    private final InterpretationEventPublisher events;
    private final SupersedeRetriedProposals supersedeRetried;
    private final int maxAttempts;
    private final Clock clock;
    /** 일정 하나 분석({@code ANALYZE}). */
    private final AnalyzeSchedule analyzeSchedule;
    /** 대화 요청이 끝나면 그동안 모인 묶음을 올려 보낸다. */
    private final PromoteWaitingBundle promoteWaiting;
    /** 달력에 물은 말의 답. 요청마다 하나다. */
    private final CalendarViewRepository views;
    /** 대화 요청이 읽힐 때 붙일 앞 턴(EARLIER). */
    private final BuildEarlierConversation buildEarlier;
    /** 모델에게 보인 앞 턴의 번호 표. 요청마다 하나다. */
    private final EarlierConversationRepository earlierItems;
    /** 대화에서 "그거 넣지 마"로 가리킨 대기 카드를 닫는다. 닫은 요청 id를 아는 것은 잡이다. */
    private final RejectScheduleProposal rejectProposals;
    /** 방 묶음 앞의 말(PREVIOUS). */
    private final RoomContextLookup roomContext;
    /** 모임 제안에 남길 방 이름 사본. */
    private final RoomNameLookup roomNames;
    /** 새 일정 제안마다 사용자 종류를 한 번 골라 적어 둔다. 사건을 내기 전에 — 앱이 카드를 그릴 때 이미 적혀 있게. */
    private final RecommendProposalCategories categoryRecommendations;
    /** AI 대화에서 고른 모임 중 지금 모임 일정을 만들 수 있는 것. */
    private final AvailableTeams availableTeams;
    /** 에이전트가 맡는 요청이면 그쪽이 답한다. */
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
            // 닫을 카드는 제안을 남긴 뒤, 잡을 끝내기 전에 닫는다. 카드마다 거절과 "이 요청이 닫았다"가 조건부 UPDATE 하나다. 그사이
            // 사용자가 수락·무시한 카드는 닫히지 않고, 그것뿐이었으면 할 일이 없었던 것이라 빈손(NOTHING_TO_CHANGE)이다 — 바꾼 것이
            // 없는데 DONE이라 하면 앱은 닫지도 않은 카드를 "넣지 않았어요"로 그린다.
            List<ScheduleProposal> dismissed = answer.dismissals().stream()
                    .filter(card -> rejectProposals.dismiss(job.userId(), card.id(), jobId))
                    .toList();
            if (answer.proposals().isEmpty()
                    && answer.viewAnswer().isEmpty()
                    && dismissed.isEmpty()
                    && answer.saidText().isEmpty()) {
                throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
            }
            // 말 답도 잡을 끝내기 전에 남긴다 — 끝났다는 알림을 받은 앱이 다시 읽을 때 있어야 한다.
            answer.saidText().ifPresent(said -> jobAnswers.save(jobId, said));
            // 보기의 답은 잡을 끝내기 전에 남긴다. 끝낸 뒤에 남기다 죽으면 DONE인 턴에 답이 없다. 남긴 뒤 끝내지 못해 다시 돌면
            // 새로 찾은 답으로 갈아 끼운다.
            answer.viewAnswer().ifPresent(view -> views.save(jobId, view));
            // 잡은 결과 하나만 가리킬 수 있다(interpretation_id는 컬럼 하나다). 나머지는 제안마다 나가는
            // 사건과 인박스 목록으로 닿는다 — 같은 입력에서 나온 것들은 묶음 id를 공유한다. 보기만 물었거나 닫기만 했으면 비어 있다.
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
     * 이 잡이 낳을 답(제안, 그리고 달력에 물었으면 그 답). <b>여기가 목적이 갈리는 유일한 자리다</b> — 앞의 선점도, 뒤의 마무리·사건·
     * 재시도도 둘이 같다. 다른 것은 어떤 지시문으로 부르느냐뿐이다.
     */
    private InterpretationAnswer produce(InterpretationJob job) {
        Optional<InterpretationAnswer> answeredByAgent = assistantTurns.answer(job);
        if (answeredByAgent.isPresent()) {
            return answeredByAgent.get();
        }
        if (job.purpose() == InterpretationPurpose.ANALYZE) {
            // 분석은 말 하나(분석할 메모)로 만들어진다.
            String notes = job.messages().getFirst().text();
            return InterpretationAnswer.proposing(
                    analyzeSchedule.analyze(job.userId(), job.targetScheduleId(), notes, job.createdAt()));
        }
        // 메신저에서 온 요청은 어느 연동의 어느 방인지를 잡이 직접 든다. 방은 대상 판정을 좁히는 가산점이고, 연동에서 온 것은
        // 언제나 확인으로 올린다. 사용자가 보낸 요청에는 없다 — 방을 모르는 채로 찾고, 자동화는 입력 출처 단위 설정을 쓴다.
        RoomOrigin room = job.roomOrigin();
        EarlierConversation earlier = earlierOf(job);
        return interpretation.interpret(
                job.userId(),
                // 말마다 제 말한 때를 기준으로 읽는다. 메모는 그 안에서 저마다 적은 때를 기준으로 읽는다.
                job.messages().stream()
                        .map(message -> new SentMessage(
                                message.text(),
                                message.memos(),
                                message.sentAt(),
                                message.post() == null ? null : message.post().speaker()))
                        .toList(),
                images.resolve(job.userId(), job.objectKeys()),
                job.source(),
                room == null ? null : room.externalRoomId(),
                room == null ? null : room.connectionId(),
                job.acceptsStepEdits(),
                job.acceptsRenames(),
                earlier,
                previousOf(room),
                teamOf(job, room),
                askedTeamsOf(job));
    }

    /**
     * AI 대화에서 {@code @}으로 고른 모임, 해석하는 지금 모임 일정을 만들 수 있는 것만. 고른 말은 제 묶음이라(묶이지 않는다) 잡의 고른
     * 모임이 곧 그 말의 고른 모임이다.
     */
    private AskedTeams askedTeamsOf(InterpretationJob job) {
        List<UUID> picked = job.messages().stream()
                .flatMap(message -> message.mentions().stream())
                .filter(mention -> mention.kind() == MessageMention.Kind.TEAM)
                .map(MessageMention::id)
                .distinct()
                .toList();
        if (picked.isEmpty()) {
            return AskedTeams.none();
        }
        return new AskedTeams(availableTeams.of(job.userId(), picked), true);
    }

    /**
     * 모임 연동에서 온 요청이면 그 모임과 제안에 남길 출처(메신저·방 이름). 방 이름을 못 읽어도 해석은 그대로 간다 — 출처 칸이 빌
     * 뿐이다.
     */
    private TeamRoute teamOf(InterpretationJob job, RoomOrigin room) {
        if (room == null || !room.fromTeam()) {
            return null;
        }
        String roomName;
        try {
            roomName =
                    roomNames.nameOf(room.connectionId(), room.externalRoomId()).orElse(null);
        } catch (RuntimeException unavailable) {
            log.warn("room name for job {} skipped: {}", job.id(), unavailable.toString());
            roomName = null;
        }
        return new TeamRoute(room.teamId(), job.inputSource(), room.externalRoomId(), roomName);
    }

    /**
     * 방 묶음 앞의 말. <b>못 읽어도 해석은 그대로 간다</b> — 앞 턴과 같은 까닭이다. 문맥 하나 때문에 잡을 재시도로 돌리면 같은 묶음을
     * 한도까지 다시 해석한다.
     */
    private List<SentMessage> previousOf(RoomOrigin room) {
        if (room == null || !room.bundled()) {
            return List.of();
        }
        try {
            return roomContext.previousOf(room.bundleId());
        } catch (RuntimeException unavailable) {
            log.warn("room context for bundle {} skipped: {}", room.bundleId(), unavailable.toString());
            return List.of();
        }
    }

    /**
     * 대화 요청이면 앞 턴을 그리고, 번호 표를 <b>모델을 부르기 전에</b> 남긴다 — 끝난 요청을 되짚을 때 모델이 무엇을 보고 번호를
     * 댔는지가 남는다. 다시 돈 시도는 다시 그려 갈아 끼운다. 대화 요청이 아니면 없다.
     *
     * <p><b>못 그려도 해석은 그대로 간다</b> — 앞 턴은 번호로 가리킨 말을 풀어 주는 덧붙임이다. 이것 하나 때문에 잡을 재시도로 돌리면
     * 같은 입력을 한도까지 다시 해석한다. 그때는 앞 턴 없이 읽고, 번호 없는 "그거"처럼 최근 일정으로 찾는다.
     */
    private EarlierConversation earlierOf(InterpretationJob job) {
        try {
            EarlierConversation earlier = buildEarlier.of(job);
            if (!earlier.isEmpty()) {
                earlierItems.save(job.id(), earlier.items());
            }
            return earlier;
        } catch (RuntimeException unavailable) {
            log.warn("earlier conversation for job {} skipped: {}", job.id(), unavailable.toString());
            return EarlierConversation.none();
        }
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
