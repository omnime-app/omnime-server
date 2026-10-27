package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationAnswer;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendProposalCategories;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

/**
 * 워커가 잡 하나를 처리하는 규칙을 고정한다 — 선점이 중복 처리를 막는 것, 일정이 없는 입력이
 * 재시도되지 않는 것, 실패가 한도에서 멈추는 것. 셋 다 큐가 아니라 여기서 서야 워커를 여러 대로
 * 늘려도 같은 보장이 유지된다. 답은 에이전트 자리({@link AssistantTurns})를 갈아 끼워 정한다.
 */
class RunInterpretationJobTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final int MAX_ATTEMPTS = 3;

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();
    private final List<InterpretationEvent> published = new ArrayList<>();
    private final InMemoryScheduleProposals savedProposals = new InMemoryScheduleProposals();
    /** 종류 추천에 넘어간 제안들. 사건이 나가기 전에 적혀야 한다 — 그 차례도 함께 본다. */
    private final List<String> recommendedFor = new ArrayList<>();
    /** 에이전트가 부른 잡. 선점에 실패한 전달은 여기까지 오지 않는다. */
    private final List<UUID> answered = new ArrayList<>();

    private final Map<UUID, String> savedAnswers = new LinkedHashMap<>();
    private final JobAnswers jobAnswers = new JobAnswers() {
        @Override
        public void save(UUID jobId, String answer) {
            savedAnswers.put(jobId, answer);
        }

        @Override
        public Map<UUID, String> answersOf(UUID userId, Collection<UUID> jobIds) {
            return Map.of();
        }
    };

    private RecommendProposalCategories recommendations = (userId, proposals, automatic) -> recommendedFor.add(
            proposals.size() + " proposals, automatic " + automatic + ", events so far " + published.size());

    /** 앞서 끝난 요청. 다시 물어볼 원본이다. */
    private InterpretationJob earlier;

    @Test
    void interpretsAClaimedJobAndMarksItDone() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        ScheduleProposal meeting = proposal("회의");

        runner(proposing(meeting)).run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(finished.interpretationId()).isEqualTo(meeting.id());
        assertThat(finished.attempts()).isEqualTo(1);
        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(
                        InterpretationEventType.INTERPRETATION_COMPLETED, InterpretationEventType.PROPOSAL_CREATED);
    }

    /** 새 일정 제안의 종류 추천은 사건을 내기 전에 적는다 — 앱이 사건을 받고 목록을 읽을 때 이미 있게. */
    @Test
    void recommendsCategoriesBeforePublishing() {
        InterpretationJob job = pendingJob("내일 3시에 회의");

        runner(proposing(proposal("회의"))).run(job.id());

        assertThat(recommendedFor).containsExactly("1 proposals, automatic false, events so far 0");
    }

    /** 메신저에서 온 잡은 사람이 보낸 것이 아니다 — 추천에 자동으로 들어온 것이라고 알린다. */
    @Test
    void recommendsAsAutomaticForAMessengerJob() {
        InterpretationJob job = jobs.save(RoomJobs.single(USER_ID, "slack", "내일 3시 회의", NOW));

        runner(proposing(proposal("회의"))).run(job.id());

        assertThat(recommendedFor).containsExactly("1 proposals, automatic true, events so far 0");
    }

    /** 추천은 덤이다 — 부르다 실패해도 잡은 끝나고 사건도 나간다. */
    @Test
    void aFailedRecommendationDoesNotFailTheJob() {
        recommendations = (userId, proposals, automatic) -> {
            throw new IllegalStateException("decision service down");
        };
        InterpretationJob job = pendingJob("내일 3시에 회의");

        runner(proposing(proposal("회의"))).run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(published).hasSize(2);
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 말로만 답한 요청도 답이다. 말 답은 잡을 끝내기 전에 남고, 잡이 가리킬 제안은 없다. */
    @Test
    void finishesAWordsOnlyAnswerAsDoneAndKeepsTheWords() {
        InterpretationJob job = pendingJob("이번 달 바빠?");

        runner(asked -> Optional.of(InterpretationAnswer.answering(List.of(), "10월에 일정이 23개예요.")))
                .run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(finished.failureReason()).isNull();
        assertThat(finished.interpretationId()).isNull();
        assertThat(savedAnswers).containsEntry(job.id(), "10월에 일정이 23개예요.");
        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(InterpretationEventType.INTERPRETATION_COMPLETED);
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 말과 제안을 함께 답하면 둘 다 남는다 — 잡은 첫 제안을 가리키고 말 답도 요청에 있다. */
    @Test
    void keepsBothTheWordsAndTheProposalsOfAnAnswer() {
        InterpretationJob job = pendingJob("내일 3시 회의 잡아줘");
        ScheduleProposal meeting = proposal("회의");

        runner(asked -> Optional.of(InterpretationAnswer.answering(List.of(meeting), "회의를 잡아 둘게요.")))
                .run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(finished.interpretationId()).isEqualTo(meeting.id());
        assertThat(savedAnswers).containsEntry(job.id(), "회의를 잡아 둘게요.");
    }

    /** 제안만 낸 답(분석·메신저)은 남길 말이 없다. */
    @Test
    void savesNoWordsForAProposalsOnlyAnswer() {
        InterpretationJob job = pendingJob("내일 3시에 회의");

        runner(proposing(proposal("회의"))).run(job.id());

        assertThat(savedAnswers).isEmpty();
    }

    /**
     * 한 입력에서 제안이 여럿 나오면 사건도 그만큼 나가야 한다 — 하나만 알리면 나머지는 앱에서 보이지
     * 않는다. 잡이 가리키는 결과는 컬럼 하나라 첫 건이고, 나머지는 묶음 id로 함께 닿는다.
     */
    @Test
    void publishesOneEventPerProposalWhenOneInputYieldsSeveral() {
        InterpretationJob job = pendingJob("시간표 사진");
        ScheduleProposal korean = proposal("국어");
        ScheduleProposal math = proposal("수학");

        runner(proposing(korean, math)).run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().interpretationId()).isEqualTo(korean.id());
        assertThat(published)
                .extracting(InterpretationEvent::type, InterpretationEvent::interpretationId)
                .containsExactly(
                        tuple(InterpretationEventType.INTERPRETATION_COMPLETED, korean.id()),
                        tuple(InterpretationEventType.PROPOSAL_CREATED, korean.id()),
                        tuple(InterpretationEventType.PROPOSAL_CREATED, math.id()));
    }

    /** 바로 일정이 된 제안은 확인 대기가 아니다 — 확정 사건으로 나간다. */
    @Test
    void publishesAnAcceptedProposalAsAConfirmedSchedule() {
        InterpretationJob job = pendingJob("내일 3시에 회의");

        runner(proposing(proposal("회의").accepted())).run(job.id());

        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(
                        InterpretationEventType.INTERPRETATION_COMPLETED, InterpretationEventType.SCHEDULE_CONFIRMED);
    }

    /** 큐가 같은 잡을 두 번 줘도, 워커가 여러 대여도 해석은 한 번만 일어나야 한다. */
    @Test
    void runsAJobOnlyOnceWhenItIsDeliveredTwice() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        RunInterpretationJob runner = runner(proposing(proposal("회의")));

        runner.run(job.id());
        runner.run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().attempts())
                .as("두 번째 전달은 선점에 실패해 아무 일도 하지 않는다")
                .isEqualTo(1);
        assertThat(answered).containsExactly(job.id());
        assertThat(published).hasSize(2);
    }

    /**
     * 에이전트가 맡지 않는 요청(모임에 붙지 않은 옛 연동의 방 글)은 일정 얘기가 아니다. 실패가 아니고, 다시 돌려도 같은 답이 나오므로
     * 재시도하지 않는다.
     */
    @Test
    void endsARequestNoAgentTakesAsNotScheduleTalkWithoutRetrying() {
        InterpretationJob job = pendingJob("오늘 점심 뭐 먹지");

        runner(AssistantTurns.NONE).run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
        assertThat(finished.failureReason()).isEqualTo(InterpretationFailureReason.NOT_SCHEDULE_TALK);
        assertThat(published)
                .extracting(InterpretationEvent::type, InterpretationEvent::interpretationId)
                .containsExactly(tuple(InterpretationEventType.INTERPRETATION_COMPLETED, null));
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 에이전트가 빈손의 까닭을 댔으면 그 까닭이 잡에 남는다 — 사용자 안내가 그 값으로 갈린다. */
    @Test
    void keepsTheReasonTheAgentGaveForFindingNothing() {
        InterpretationJob job = pendingJob("그거 4시로");

        runner(asked -> {
                    throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
                })
                .run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
        assertThat(finished.failureReason()).isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE);
        assertThat(savedAnswers).isEmpty();
        assertThat(queue.enqueued()).isEmpty();
    }

    @Test
    void putsAFailedJobBackOnTheQueueUntilTheAttemptLimit() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        RunInterpretationJob runner = failingRunner();

        runner.run(job.id());

        InterpretationJob retried = jobs.findById(job.id()).orElseThrow();
        assertThat(retried.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(retried.lastError()).contains("openrouter is down");
        assertThat(queue.enqueued()).containsExactly(job.id());
        assertThat(published).as("되돌려 다시 싣는 동안에는 끝났다고 알리지 않는다").isEmpty();
    }

    /**
     * <b>{@code RuntimeException}만 잡으면 {@code Error}가 이 자리를 그냥 지나간다.</b> 그러면 잡은
     * {@code RUNNING}인 채 남고 사유도 비어, 스윕이 되찾을 때까지 사용자는 아무 소식도 받지 못한다 —
     * 실제로 그렇게 15분을 기다린 잡이 있었다. 실행 중인 JVM 아래에서 클래스가 바뀌어 링크 오류가
     * 났고, 그것은 {@code Exception}이 아니다.
     */
    @Test
    void catchesAnErrorTooInsteadOfLeavingTheJobRunning() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        RunInterpretationJob runner = runner(asked -> {
            throw new NoSuchMethodError("SchedulePrompt.text()");
        });

        runner.run(job.id());

        InterpretationJob retried = jobs.findById(job.id()).orElseThrow();
        assertThat(retried.status())
                .as("사유 없이 RUNNING으로 굳으면 스윕이 되찾을 때까지 아무도 모른다")
                .isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(retried.lastError()).contains("NoSuchMethodError");
        assertThat(queue.enqueued()).containsExactly(job.id());
    }

    /** 힙이 무너진 상태에서 잡을 정리하려 드는 것은 의미가 없다. 워커 루프가 멈추도록 그대로 올린다. */
    @Test
    void letsAVirtualMachineErrorThrough() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        RunInterpretationJob runner = runner(asked -> {
            throw new StackOverflowError();
        });

        assertThatThrownBy(() -> runner.run(job.id())).isInstanceOf(StackOverflowError.class);
    }

    @Test
    void stopsRetryingAtTheAttemptLimitAndFailsTheJob() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        RunInterpretationJob runner = failingRunner();

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            runner.run(job.id());
        }

        InterpretationJob failed = jobs.findById(job.id()).orElseThrow();
        assertThat(failed.status()).isEqualTo(InterpretationJobStatus.FAILED);
        assertThat(failed.failureReason()).isEqualTo(InterpretationFailureReason.PROVIDER_FAILED);
        assertThat(failed.attempts()).isEqualTo(MAX_ATTEMPTS);
        assertThat(queue.enqueued()).as("한도에 닿으면 더 싣지 않는다").hasSize(MAX_ATTEMPTS - 1);
        assertThat(published)
                .as("마지막 실패에서만 끝났다고 알린다")
                .extracting(InterpretationEvent::type)
                .containsExactly(InterpretationEventType.INTERPRETATION_COMPLETED);
    }

    /**
     * 해석하는 사이 스윕이 잡을 먼저 끝냈으면 끝을 적지 못한다(0행). 그래도 제안은 이미 저장돼 인박스에 보이므로 사건은 그대로 나가고,
     * 잡은 스윕이 적은 대로 남는다.
     */
    @Test
    void keepsTheResultInTheInboxWhenTheJobWasFinishedElsewhere() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        ScheduleProposal meeting = proposal("회의");

        runner(asked -> {
                    jobs.finishFailed(
                            asked.id(), InterpretationFailureReason.PROVIDER_FAILED, "time budget exceeded", NOW);
                    return Optional.of(InterpretationAnswer.proposing(List.of(meeting)));
                })
                .run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.FAILED);
        assertThat(finished.interpretationId()).isNull();
        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(
                        InterpretationEventType.INTERPRETATION_COMPLETED, InterpretationEventType.PROPOSAL_CREATED);
        assertThat(queue.enqueued()).as("끝난 잡을 다시 돌리지 않는다").isEmpty();
    }

    /** 다시 물어본 요청이 결과를 내면 원본이 남긴 확인 대기 제안을 거둔다 — 같은 일정이 인박스에 두 번 보이지 않게. */
    @Test
    void supersedesTheOriginalsPendingProposalsOnceARetrySucceeds() {
        ScheduleProposal original = earlierAnswer("회식");
        InterpretationJob retry = retryOfTheEarlierJob();

        runner(proposing(proposal("회식"))).run(retry.id());

        assertThat(statusOf(original)).isEqualTo(ProposalStatus.REJECTED);
    }

    /** 재시도가 빈손으로 끝나면 원본은 그대로 남는다 — 거두면 사용자는 아무것도 얻지 못한 채 다시 시도할 길만 잃는다. */
    @Test
    void keepsTheOriginalsProposalsWhenARetryFindsNothing() {
        ScheduleProposal original = earlierAnswer("회식");
        InterpretationJob retry = retryOfTheEarlierJob();

        runner(AssistantTurns.NONE).run(retry.id());

        assertThat(statusOf(original)).isEqualTo(ProposalStatus.PENDING);
    }

    /** 대화 요청이 끝나면 그동안 모인 묶음이 올라가 커밋 뒤 큐에 실린다. 시간 예산은 올라선 때부터 잰다. */
    @Test
    void promotesTheWaitingBundleOnceAConversationRequestIsDone() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        InterpretationJob bundle = waitingBundle("장소는 강남");

        runner(proposing(proposal("회의"))).run(job.id());

        InterpretationJob promoted = jobs.findById(bundle.id()).orElseThrow();
        assertThat(promoted.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(promoted.queuedAt()).isEqualTo(NOW);
        assertThat(queue.enqueued()).containsExactly(bundle.id());
    }

    @Test
    void promotesTheWaitingBundleWhenTheRequestFoundNoSchedule() {
        InterpretationJob job = pendingJob("오늘 점심 뭐 먹지");
        InterpretationJob bundle = waitingBundle("아 그리고");

        runner(AssistantTurns.NONE).run(job.id());

        assertThat(jobs.findById(bundle.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(queue.enqueued()).containsExactly(bundle.id());
    }

    /** 마지막 시도가 실패해 끝나도 올라간다. 되돌려 다시 싣는 동안에는 아직 앞의 것이 돌고 있으므로 기다린다. */
    @Test
    void promotesTheWaitingBundleOnlyAfterTheFinalFailure() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        InterpretationJob bundle = waitingBundle("장소는 강남");
        RunInterpretationJob runner = failingRunner();

        runner.run(job.id());
        runner.run(job.id());
        assertThat(jobs.findById(bundle.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.WAITING);
        runner.run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.FAILED);
        assertThat(jobs.findById(bundle.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(queue.enqueued()).containsExactly(job.id(), job.id(), bundle.id());
    }

    /** 가장 먼저 줄에 선 묶음 하나만 올라간다. 둘을 함께 올리면 한 사람의 대화가 다시 동시에 읽힌다. */
    @Test
    void promotesOnlyTheOldestWaitingBundle() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        InterpretationJob older = waitingBundle("먼저 모인 것");
        InterpretationJob newer = waitingBundle("넘쳐서 새로 모인 것");

        runner(proposing(proposal("회의"))).run(job.id());

        assertThat(jobs.findById(older.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(jobs.findById(newer.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(queue.enqueued()).containsExactly(older.id());
    }

    /** 다른 대화 요청이 아직 대기·실행 중이면 올리지 않는다 — 그것이 끝날 때 올라간다. */
    @Test
    void doesNotPromoteWhileAnotherConversationRequestIsInFlight() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        InterpretationJob stillPending = pendingJob("아직 대기 중");
        InterpretationJob bundle = waitingBundle("장소는 강남");

        runner(proposing(proposal("회의"))).run(job.id());

        assertThat(jobs.findById(bundle.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(jobs.findById(stillPending.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 메신저 잡은 대화 요청이 아니다 — 끝나도 기다리는 묶음을 올리지 않는다. */
    @Test
    void doesNotPromoteAfterAMessengerJob() {
        InterpretationJob fromMessenger = jobs.save(RoomJobs.single(USER_ID, "slack", "내일 3시 회의", NOW));
        InterpretationJob bundle = waitingBundle("장소는 강남");

        runner(proposing(proposal("회의"))).run(fromMessenger.id());

        assertThat(jobs.findById(bundle.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 앞의 대화 요청이 끝났다는 이유로 기다리는 묶음이 올라서며 만든 사건은 없다. 앱은 묶음의 잡을 되묻는다. */
    @Test
    void publishesNothingExtraForAPromotion() {
        InterpretationJob job = pendingJob("오늘 점심 뭐 먹지");
        waitingBundle("아 그리고");

        runner(AssistantTurns.NONE).run(job.id());

        assertThat(published).extracting(InterpretationEvent::jobId).containsExactly(job.id());
    }

    /** 올려 보내기가 죽어도 잡은 이미 끝났다 — 재시도로 돌리면 끝난 해석을 다시 부른다. 남은 묶음은 스윕이 올린다. */
    @Test
    void keepsTheJobDoneWhenPromotionFails() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        InterpretationJob bundle = waitingBundle("장소는 강남");
        PromoteWaitingBundle unavailable =
                new PromoteWaitingBundle(jobs, queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC)) {
                    @Override
                    public Optional<InterpretationJob> promote(UUID userId) {
                        throw new IllegalStateException("database is down");
                    }
                };

        runner(proposing(proposal("회의")), unavailable).run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(jobs.findById(bundle.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(queue.enqueued()).isEmpty();
    }

    private InterpretationJob waitingBundle(String text) {
        return jobs.save(InterpretationJob.userSubmitted(
                        USER_ID,
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(null, text, List.of(), List.of(), NOW, null),
                        false,
                        false)
                .waiting());
    }

    private InterpretationJob pendingJob(String text) {
        return jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, text, List.of(), List.of(), NOW, null),
                false,
                false));
    }

    /** 앞서 끝난 요청 하나와 그것이 남긴 확인 대기 제안을 둔다. */
    private ScheduleProposal earlierAnswer(String title) {
        earlier = pendingJob("회식하자");
        ScheduleProposal card = savedProposals.save(proposal(title));
        jobs.claim(earlier.id(), NOW);
        jobs.finishDone(earlier.id(), card.id(), NOW);
        return card;
    }

    private InterpretationJob retryOfTheEarlierJob() {
        return jobs.save(InterpretationJob.retryOf(jobs.findById(earlier.id()).orElseThrow(), "다음 주 금요일 7시야", NOW));
    }

    private ProposalStatus statusOf(ScheduleProposal proposal) {
        return savedProposals
                .findByIdAndUserId(proposal.id(), USER_ID)
                .orElseThrow()
                .status();
    }

    private static ScheduleProposal proposal(String title) {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                List.of(),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "내일 3시 " + title,
                List.of(),
                new ScheduleDraft(
                        title,
                        OffsetDateTime.parse("2026-09-01T15:00+09:00"),
                        null,
                        null,
                        null,
                        OffsetDateTime.parse("2026-09-01T16:00+09:00"),
                        false,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown());
    }

    private static AssistantTurns proposing(ScheduleProposal... proposals) {
        return asked -> Optional.of(InterpretationAnswer.proposing(List.of(proposals)));
    }

    private RunInterpretationJob failingRunner() {
        return runner(asked -> {
            throw new IllegalStateException("openrouter is down");
        });
    }

    private RunInterpretationJob runner(AssistantTurns turns) {
        return runner(turns, new PromoteWaitingBundle(jobs, queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    private RunInterpretationJob runner(AssistantTurns turns, PromoteWaitingBundle promoteWaiting) {
        AssistantTurns recordingTurns = job -> {
            answered.add(job.id());
            return turns.answer(job);
        };
        return new RunInterpretationJob(
                jobs,
                queue,
                published::add,
                new SupersedeRetriedProposals(jobs, savedProposals),
                MAX_ATTEMPTS,
                Clock.fixed(NOW, ZoneOffset.UTC),
                promoteWaiting,
                recommendations,
                recordingTurns,
                jobAnswers);
    }
}
