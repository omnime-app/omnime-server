package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.AnsweringReader;
import com.jaeychoi.omnime.domain.interpretation.ai.DetectDuplicateSchedule;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationAnswer;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationImage;
import com.jaeychoi.omnime.domain.interpretation.ai.ResolveScheduleTarget;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader;
import com.jaeychoi.omnime.domain.interpretation.ai.SentMessage;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.conversation.ConversationWindow;
import com.jaeychoi.omnime.domain.interpretation.earlier.BuildEarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.earlier.InMemoryEarlierConversations;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DismissedProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendProposalCategories;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;
import com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup;
import com.jaeychoi.omnime.domain.interpretation.view.InMemoryCalendarViews;
import com.jaeychoi.omnime.domain.interpretation.view.ListRequestViews;

/**
 * 워커가 잡 하나를 처리하는 규칙을 고정한다 — 선점이 중복 처리를 막는 것, 일정이 없는 입력이
 * 재시도되지 않는 것, 실패가 한도에서 멈추는 것. 셋 다 큐가 아니라 여기서 서야 워커를 여러 대로
 * 늘려도 같은 보장이 유지된다.
 */
class RunInterpretationJobTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID ASSET_ID = UUID.randomUUID();
    private static final int MAX_ATTEMPTS = 3;
    private static final int MAX_EVENTS = 5;

    private static final String SCHEDULE_JSON =
            """
            {"events":[{"confidence":0.9,"schedule":{"title":"회의","startAt":"2026-09-01T15:00:00+09:00","allDay":false}}]}
            """;
    private static final String TWO_SCHEDULES_JSON =
            """
            {"events":[{"confidence":0.9,"schedule":{"title":"국어","startAt":"2026-09-01T09:00:00+09:00"}},
                       {"confidence":0.9,"schedule":{"title":"수학","startAt":"2026-09-01T10:00:00+09:00"}}]}
            """;
    private static final String NOTHING_JSON = """
            {"events":[]}
            """;

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();
    private final List<InterpretationEvent> published = new ArrayList<>();
    /** 종류 추천에 넘어간 제안들. 사건이 나가기 전에 적혀야 한다 — 그 차례도 함께 본다. */
    private final List<String> recommendedFor = new ArrayList<>();

    /** AI 대화에서 고른 모임 중 만들 수 있는 것. 시험마다 바꾼다. */
    private AvailableTeams availableTeams = AvailableTeams.NONE;

    private AssistantTurns assistantTurns = AssistantTurns.NONE;
    private final java.util.Map<UUID, String> savedAnswers = new java.util.LinkedHashMap<>();
    private final JobAnswers jobAnswers = new JobAnswers() {
        @Override
        public void save(UUID jobId, String answer) {
            savedAnswers.put(jobId, answer);
        }

        @Override
        public java.util.Map<UUID, String> answersOf(UUID userId, java.util.Collection<UUID> jobIds) {
            return java.util.Map.of();
        }
    };

    private RecommendProposalCategories recommendations = (userId, proposals, automatic) -> {
        recommendedFor.add(proposals.size() + " proposals, events so far " + published.size());
    };
    private final List<List<String>> resolved = new ArrayList<>();
    private final InMemoryScheduleProposals savedProposals = new InMemoryScheduleProposals();
    private final FixedCalendarViewLookup calendar = new FixedCalendarViewLookup();
    private final InMemoryCalendarViews views = new InMemoryCalendarViews();
    private final InMemoryEarlierConversations earlierItems = new InMemoryEarlierConversations();
    /** 방 묶음 앞의 말. 묶음 id → 가명이 붙은 말. */
    private final Map<UUID, List<SentMessage>> roomContexts = new HashMap<>();
    /** 대기 카드를 닫는 자리. 경합을 흉내 내는 시험이 갈아 끼운다. */
    private RejectScheduleProposal rejectProposals = new RejectScheduleProposal(savedProposals);
    /** 수락한 새 일정 제안 → 만든 일정. 시험이 채운다. */
    private final Map<UUID, UUID> created = new HashMap<>();
    /** 자동화 설정을 고를 때 넘어온 연동. 제안 하나마다 한 번이다. */
    private final List<Optional<UUID>> reviewedConnections = new ArrayList<>();

    private Map<UUID, UUID> createdOf(UUID userId, Collection<UUID> proposalIds) {
        return proposalIds.stream()
                .filter(created::containsKey)
                .collect(Collectors.toMap(Function.identity(), created::get));
    }

    @Test
    void interpretsAClaimedJobAndMarksItDone() {
        InterpretationJob job = pendingJob("내일 3시에 회의");

        runner(SCHEDULE_JSON).run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(finished.interpretationId()).isNotNull();
        assertThat(finished.attempts()).isEqualTo(1);
        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(
                        InterpretationEventType.INTERPRETATION_COMPLETED, InterpretationEventType.PROPOSAL_CREATED);
    }

    /**
     * 한 입력에서 제안이 여럿 나오면 사건도 그만큼 나가야 한다 — 하나만 알리면 나머지는 앱에서 보이지
     * 않는다. 잡이 가리키는 결과는 컬럼 하나라 첫 건이고, 나머지는 묶음 id로 함께 닿는다.
     */
    /** 새 일정 제안의 종류 추천은 사건을 내기 전에 적는다 — 앱이 사건을 받고 목록을 읽을 때 이미 있게. */
    @Test
    void recommendsCategoriesBeforePublishing() {
        InterpretationJob job = pendingJob("내일 3시에 회의");

        runner(SCHEDULE_JSON).run(job.id());

        assertThat(recommendedFor).containsExactly("1 proposals, events so far 0");
    }

    /** 에이전트가 맡은 요청은 해석 길을 타지 않는다. 말 답은 잡을 끝내기 전에 남고, 제안은 해석 길과 같은 사건으로 나간다. */
    @Test
    void anAgentAnsweredRequestKeepsItsWordsAndPublishesItsProposals() {
        InterpretationJob job = pendingJob("이번 달 바빠?");
        assistantTurns = asked -> Optional.of(InterpretationAnswer.answering(List.of(), "10월에 일정이 23개예요."));

        runner("{\"events\":[{\"action\":\"CREATE\",\"schedule\":{\"title\":\"옛 길이 읽으면 안 됨\"}}]}")
                .run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(finished.interpretationId()).isNull();
        assertThat(savedAnswers).containsEntry(job.id(), "10월에 일정이 23개예요.");
        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(InterpretationEventType.INTERPRETATION_COMPLETED);
    }

    /**
     * AI 대화에서 고른 모임은 해석하는 지금 만들 수 있는 것만 넘긴다 — 그사이 나간 모임은 빠진다. 새 일정은 남은 모임의 요청한 모임
     * 제안이 된다.
     */
    @Test
    void passesOnlyThePickedTeamsThatAreStillAvailable() {
        UUID running = UUID.randomUUID();
        UUID left = UUID.randomUUID();
        List<List<UUID>> askedFor = new ArrayList<>();
        availableTeams = (userId, teamIds) -> {
            askedFor.add(teamIds);
            return teamIds.stream().filter(running::equals).toList();
        };
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(
                        null,
                        "@러닝 @독서 내일 3시에 회의",
                        List.of(),
                        List.of(),
                        NOW,
                        null,
                        List.of(MessageMention.team(running, 0, 3), MessageMention.team(left, 4, 3))),
                true,
                true));

        runner(SCHEDULE_JSON).run(job.id());

        assertThat(askedFor).containsExactly(List.of(running, left));
        assertThat(savedProposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .singleElement()
                .satisfies(proposal -> {
                    assertThat(proposal.team().asked()).isTrue();
                    assertThat(proposal.team().teamId()).isEqualTo(running);
                });
    }

    /** 모임을 고르지 않은 요청은 모임을 묻지도 않는다. */
    @Test
    void doesNotAskForTeamsWhenNoneArePicked() {
        availableTeams = (userId, teamIds) -> {
            throw new AssertionError("고른 모임이 없는데 모임을 물었다");
        };

        runner(SCHEDULE_JSON).run(pendingJob("내일 3시에 회의").id());

        assertThat(published).isNotEmpty();
    }

    /** 추천은 덤이다 — 부르다 실패해도 잡은 끝나고 사건도 나간다. */
    @Test
    void aFailedRecommendationDoesNotFailTheJob() {
        recommendations = (userId, proposals, automatic) -> {
            throw new IllegalStateException("decision service down");
        };
        InterpretationJob job = pendingJob("내일 3시에 회의");

        runner(SCHEDULE_JSON).run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(published).hasSize(2);
    }

    @Test
    void publishesOneEventPerProposalWhenOneInputYieldsSeveral() {
        InterpretationJob job = pendingJob("시간표 사진");

        runner(TWO_SCHEDULES_JSON).run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(
                        InterpretationEventType.INTERPRETATION_COMPLETED,
                        InterpretationEventType.PROPOSAL_CREATED,
                        InterpretationEventType.PROPOSAL_CREATED);
        assertThat(published).extracting(InterpretationEvent::interpretationId).doesNotContainNull();
    }

    /**
     * 달력에 물은 말만 온 요청은 제안 없이 답이다. 맞은 일정이 하나도 없어도("비어 있어요") 찾아 본 결과라 {@code DONE}이고
     * {@code NO_SCHEDULE}이 아니다. 잡이 가리킬 제안은 없고, 답은 요청에 남는다.
     */
    @Test
    void finishesAViewOnlyRequestAsDoneEvenWithNothingFound() {
        InterpretationJob job = pendingJob("10월 6일 일정 뭐 있어?");

        runner("""
                {"events":[],"view":{"from":"2026-10-06","to":"2026-10-07"}}
                """)
                .run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(finished.failureReason()).isNull();
        assertThat(finished.interpretationId()).isNull();
        assertThat(views.of(job.id()).total()).isZero();
        assertThat(views.of(job.id()).conditions().from()).isEqualTo(java.time.LocalDate.of(2026, 10, 6));
        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(InterpretationEventType.INTERPRETATION_COMPLETED);
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 보기와 추가를 섞어 말하면 한 턴에 둘 다 남는다 — 잡은 첫 제안을 가리키고 보기의 답도 요청에 있다. */
    @Test
    void keepsBothTheProposalsAndTheViewOfAMixedRequest() {
        InterpretationJob job = pendingJob("내일 3시 회의 잡고 10월 6일 일정 보여줘");

        runner(
                        """
                {"events":[{"confidence":0.9,"schedule":{"title":"회의","startAt":"2026-09-01T15:00:00+09:00"}}],
                 "view":{"from":"2026-10-06","to":"2026-10-07"}}
                """)
                .run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(finished.interpretationId()).isNotNull();
        assertThat(views.of(job.id())).isNotNull();
    }

    /** 보기가 없는 요청에는 답을 남기지 않는다. */
    @Test
    void storesNoViewForARequestThatDidNotAsk() {
        InterpretationJob job = pendingJob("내일 3시에 회의");

        runner(SCHEDULE_JSON).run(job.id());

        assertThat(views.of(job.id())).isNull();
    }

    /** 큐가 같은 잡을 두 번 줘도, 워커가 여러 대여도 해석은 한 번만 일어나야 한다. */
    @Test
    void runsAJobOnlyOnceWhenItIsDeliveredTwice() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        RunInterpretationJob runner = runner(SCHEDULE_JSON);

        runner.run(job.id());
        runner.run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().attempts())
                .as("두 번째 전달은 선점에 실패해 아무 일도 하지 않는다")
                .isEqualTo(1);
        assertThat(published).hasSize(2);
    }

    /** 잡담 메시지는 실패가 아니다. 다시 돌려도 같은 답이 나오므로 재시도하지 않는다. */
    @Test
    void doesNotRetryAnInputThatHasNoSchedule() {
        InterpretationJob job = pendingJob("오늘 점심 뭐 먹지");

        runner(NOTHING_JSON).run(job.id());

        assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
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
        RunInterpretationJob runner = runner(request -> {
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
        RunInterpretationJob runner = runner(request -> {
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
        assertThat(failed.attempts()).isEqualTo(MAX_ATTEMPTS);
        assertThat(queue.enqueued()).as("한도에 닿으면 더 싣지 않는다").hasSize(MAX_ATTEMPTS - 1);
    }

    /** 저장한 것은 객체 키이고, 만료되는 읽기 주소는 실행 시점에 발급한다. */
    @Test
    void resolvesImageUrlsWhenTheJobRunsRatherThanWhenItIsQueued() {
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, null, List.of("me/a.png"), List.of(), NOW, null),
                false,
                false));

        runner(SCHEDULE_JSON).run(job.id());

        assertThat(resolved).containsExactly(List.of("me/a.png"));
    }

    /**
     * 사진에서 만든 제안은 그 사진을 가리켜야 한다. 잡이 든 것은 객체 키뿐이라, 자산 id는 주소를
     * 발급하는 자리에서 함께 나온다 — 그게 아니면 수락한 뒤에 원본으로 돌아갈 방법이 없다.
     */
    @Test
    void carriesTheResolvedAssetIntoTheProposalAsItsSource() {
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, null, List.of("me/a.png"), List.of(), NOW, null),
                false,
                false));

        runner(SCHEDULE_JSON).run(job.id());

        assertThat(savedProposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .singleElement()
                .satisfies(proposal -> assertThat(proposal.sourceAssetIds()).containsExactly(ASSET_ID));
    }

    /** 텍스트만 들어온 잡은 볼 사진이 없다. 근거는 빈 목록이지 null이 아니다. */
    @Test
    void leavesTheSourceEmptyForATextOnlyJob() {
        InterpretationJob job = pendingJob("내일 3시에 회의");

        runner(SCHEDULE_JSON).run(job.id());

        assertThat(savedProposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .singleElement()
                .satisfies(proposal -> assertThat(proposal.sourceAssetIds()).isEmpty());
    }

    /** 보관했다 다시 보낸 요청이라도 "내일"은 처음 보낸 날로 푼다. 해석이 도는 때(NOW)가 아니다. */
    @Test
    void readsARequestAtTheTimeTheUserSentIt() {
        Instant sentAt = NOW.minus(Duration.ofDays(3));
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시 치과", List.of(), List.of(), sentAt, null),
                false,
                false));
        List<ScheduleReader.Input> read = new ArrayList<>();

        readingRunner(recording(read)).run(job.id());

        assertThat(read)
                .singleElement()
                .satisfies(input -> assertThat(input.now().toInstant()).isEqualTo(sentAt));
    }

    /**
     * 큐가 밀려 늦게 돌아도 메시지 속 "내일"은 메시지가 방에 올라온 날로 푼다. 방 묶음은 여러 사람의 말이라 <b>말마다</b> 제
     * 올라온 시각이 기준이다. 자동화 설정을 고르는 연동은 잡이 든 것이다.
     */
    @Test
    void readsEachRoomPostAtTheTimeItWasPostedAndReviewsWithTheJobsConnection() {
        Instant firstPostedAt = NOW.minus(Duration.ofHours(30));
        Instant secondPostedAt = NOW.minus(Duration.ofHours(29));
        RoomOrigin origin = new RoomOrigin(UUID.randomUUID(), "room-1", UUID.randomUUID(), null);
        InterpretationJob job = jobs.save(InterpretationJob.fromRoom(
                USER_ID,
                "slack",
                origin,
                List.of(
                        InterpretationMessage.posted(
                                "내일 저녁 회식 어때", firstPostedAt, new RoomPost(UUID.randomUUID(), "A")),
                        InterpretationMessage.posted(
                                "좋아요 내일 7시", secondPostedAt, new RoomPost(UUID.randomUUID(), "B"))),
                NOW));
        List<ScheduleReader.Input> read = new ArrayList<>();

        readingRunner(input -> {
                    read.add(input);
                    return new ScheduleReader.Reading(SCHEDULE_JSON, "test-model", "test");
                })
                .run(job.id());

        assertThat(read).singleElement().satisfies(input -> {
            assertThat(input.messages())
                    .extracting(message -> message.saidAt().toInstant())
                    .containsExactly(firstPostedAt, secondPostedAt);
            assertThat(input.now().getZone()).as("사용자 시간대로 푼다").isEqualTo(ZoneId.of("Asia/Seoul"));
            assertThat(input.automatic()).isTrue();
        });
        assertThat(reviewedConnections).containsExactly(Optional.of(origin.connectionId()));
    }

    /** 8월 20일에 적은 메모의 "내일"은 해석이 도는 날이 아니라 적은 날로 푼다. 보낸 글은 보낸 때가 기준이다. */
    @Test
    void readsAMemoAtTheTimeItWasWritten() {
        Instant writtenAt = Instant.parse("2026-08-20T04:05:00Z");
        Instant sentAt = NOW.minus(Duration.ofHours(1));
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(
                        null, "", List.of(), List.of(new WrittenNote("내일 민지랑 저녁", writtenAt)), sentAt, null),
                false,
                false));
        List<ScheduleReader.Input> read = new ArrayList<>();

        readingRunner(recording(read)).run(job.id());

        assertThat(read).singleElement().satisfies(input -> {
            assertThat(input.messages()).singleElement().satisfies(memo -> {
                assertThat(memo.text()).isEqualTo("내일 민지랑 저녁");
                assertThat(memo.kind()).isEqualTo(ScheduleReader.MessageKind.WRITTEN);
                assertThat(memo.saidAt().toInstant()).isEqualTo(writtenAt);
                assertThat(memo.saidAt().toLocalDate()).isEqualTo(java.time.LocalDate.of(2026, 8, 20));
            });
            assertThat(input.now().toInstant()).isEqualTo(sentAt);
        });
    }

    /**
     * 말이 여럿인 요청은 <b>말마다</b> 제 메모(적은 때 기준)를 먼저, 그 말의 글(그 말을 보낸 때 기준)을 그다음으로 읽힌다.
     * 자정을 넘겨 이어 보낸 "내일"이 앞의 말을 보낸 때로 풀리면 하루가 어긋난다. 사진은 말의 차례대로 모두 읽힌다.
     */
    @Test
    void readsEachMessageAtItsOwnSentTimeWithItsMemosFirst() {
        Instant firstSentAt = NOW.minus(Duration.ofMinutes(30));
        Instant secondSentAt = NOW.minus(Duration.ofMinutes(5));
        Instant writtenAt = Instant.parse("2026-08-20T04:05:00Z");
        InterpretationJob job = jobs.save(new InterpretationJob(
                UUID.randomUUID(),
                USER_ID,
                "image",
                List.of(
                        new InterpretationMessage(
                                UUID.randomUUID(),
                                "내일 3시 회의",
                                List.of("me/1.png"),
                                List.of(new WrittenNote("회의 자료 챙기기", writtenAt)),
                                firstSentAt,
                                null),
                        new InterpretationMessage(null, "장소는 강남", List.of("me/2.png"), List.of(), secondSentAt, null)),
                null,
                null,
                0,
                InterpretationJobStatus.PENDING,
                0,
                null,
                null,
                null,
                firstSentAt,
                firstSentAt,
                firstSentAt,
                null,
                null,
                InterpretationPurpose.INTERPRET,
                null,
                false,
                false));
        List<ScheduleReader.Input> read = new ArrayList<>();

        readingRunner(recording(read)).run(job.id());

        assertThat(read).singleElement().satisfies(input -> {
            assertThat(input.messages())
                    .extracting(ScheduleReader.Message::text, ScheduleReader.Message::kind, message -> message.saidAt()
                            .toInstant())
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(
                                    "회의 자료 챙기기", ScheduleReader.MessageKind.WRITTEN, writtenAt),
                            org.assertj.core.groups.Tuple.tuple(
                                    "내일 3시 회의", ScheduleReader.MessageKind.SENT, firstSentAt),
                            org.assertj.core.groups.Tuple.tuple(
                                    "장소는 강남", ScheduleReader.MessageKind.SENT, secondSentAt));
            assertThat(input.now().toInstant()).as("사진의 기준은 마지막 말을 보낸 때다").isEqualTo(secondSentAt);
            assertThat(input.imageUrls())
                    .containsExactly(
                            URI.create("https://signed.example/me/1.png"),
                            URI.create("https://signed.example/me/2.png"));
        });
        assertThat(resolved).containsExactly(List.of("me/1.png", "me/2.png"));
    }

    /** 다시 보내며 덧붙인 한 줄은 새 말이지만 본문이 아니라 HINT 란으로 간다. 원문의 말은 처음 보낸 때로 읽힌다. */
    @Test
    void readsARetryCorrectionAsTheHintNotAsAMessage() {
        Instant sentAt = NOW.minus(Duration.ofDays(3));
        InterpretationJob original = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "회식하자", List.of(), List.of(), sentAt, null),
                false,
                false));
        InterpretationJob retry = jobs.save(InterpretationJob.retryOf(original, "다음 주 금요일 7시야", NOW));
        List<ScheduleReader.Input> read = new ArrayList<>();

        readingRunner(recording(read)).run(retry.id());

        assertThat(read).singleElement().satisfies(input -> {
            assertThat(input.messages()).singleElement().satisfies(message -> {
                assertThat(message.text()).isEqualTo("회식하자");
                assertThat(message.saidAt().toInstant()).isEqualTo(sentAt);
            });
            assertThat(input.hint()).isEqualTo("다음 주 금요일 7시야");
        });
    }

    private static ScheduleReader recording(List<ScheduleReader.Input> read) {
        return input -> {
            read.add(input);
            return new ScheduleReader.Reading(NOTHING_JSON, "test-model", "test");
        };
    }

    /** 대화 요청이 끝나면 그동안 모인 묶음이 올라가 커밋 뒤 큐에 실린다. 시간 예산은 올라선 때부터 잰다. */
    @Test
    void promotesTheWaitingBundleOnceAConversationRequestIsDone() {
        InterpretationJob job = pendingJob("내일 3시에 회의");
        InterpretationJob bundle = waitingBundle("장소는 강남");

        runner(SCHEDULE_JSON).run(job.id());

        InterpretationJob promoted = jobs.findById(bundle.id()).orElseThrow();
        assertThat(promoted.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(promoted.queuedAt()).isEqualTo(NOW);
        assertThat(queue.enqueued()).containsExactly(bundle.id());
    }

    @Test
    void promotesTheWaitingBundleWhenTheRequestFoundNoSchedule() {
        InterpretationJob job = pendingJob("오늘 점심 뭐 먹지");
        InterpretationJob bundle = waitingBundle("아 그리고");

        runner(NOTHING_JSON).run(job.id());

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

        runner(SCHEDULE_JSON).run(job.id());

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

        runner(SCHEDULE_JSON).run(job.id());

        assertThat(jobs.findById(bundle.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(jobs.findById(stillPending.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 앞의 대화 요청이 끝났다는 이유로 기다리는 묶음이 올라서며 만든 사건은 없다. 앱은 묶음의 잡을 되묻는다. */
    @Test
    void publishesNothingExtraForAPromotion() {
        InterpretationJob job = pendingJob("오늘 점심 뭐 먹지");
        waitingBundle("아 그리고");

        runner(NOTHING_JSON).run(job.id());

        assertThat(published).extracting(InterpretationEvent::jobId).containsExactly(job.id());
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

    /**
     * 대화 요청은 앞 턴을 그려 읽힌다 — 번호 표는 모델을 부르기 전에 요청에 남고, 모델이 댄 번호는 그 표로 풀린다. "아니 4시로"가 대기
     * 중인 새 일정을 가리키면 고친 새 제안이 이 요청의 결과이고 옛 제안은 고쳐졌다고 남는다.
     */
    @Test
    void readsAConversationRequestWithItsEarlierTurnsAndKeepsTheNumberTable() {
        InterpretationJob before = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(
                        null, "내일 3시 회의", List.of(), List.of(), NOW.minus(Duration.ofMinutes(5)), null),
                false,
                false));
        ScheduleProposal meeting = savedProposals.save(ScheduleProposal.pending(
                USER_ID,
                null,
                com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType.CREATE,
                List.of(),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "내일 3시 회의",
                List.of(),
                new com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft(
                        "회의",
                        java.time.OffsetDateTime.parse("2026-09-01T15:00+09:00"),
                        null,
                        null,
                        null,
                        java.time.OffsetDateTime.parse("2026-09-01T16:00+09:00"),
                        false,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null),
                com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace.unknown()));
        jobs.claim(before.id(), NOW);
        jobs.finishDone(before.id(), meeting.id(), NOW);
        InterpretationJob job = pendingJob("아니 4시로");
        List<String> seen = new ArrayList<>();
        ScheduleReader reader = input -> {
            seen.add(input.earlier());
            return new ScheduleReader.Reading(
                    """
                    {"events":[{"action":"UPDATE","confidence":0.95,"ref":1,"reference":{"scope":"ONE"},
                                "changes":{"timeOfDay":"16:00"}}]}
                    """,
                    "test-model",
                    "test");
        };

        readingRunner(reader).run(job.id());

        assertThat(seen)
                .containsExactly(
                        """
                        EARLIER
                        user: "내일 3시 회의" -> [1] 회의 · 2026-09-01 15:00-16:00 · pending
                        """);
        assertThat(earlierItems.findByJobId(job.id()))
                .containsExactly(new com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItem(
                        1, com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItemKind.PROPOSAL, meeting.id()));
        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        ScheduleProposal corrected =
                savedProposals.findByIdAndUserId(meeting.id(), USER_ID).orElseThrow();
        assertThat(corrected.status()).isEqualTo(ProposalStatus.CORRECTED);
        assertThat(corrected.correctedById()).isEqualTo(finished.interpretationId());
        ScheduleProposal fresh = savedProposals
                .findByIdAndUserId(finished.interpretationId(), USER_ID)
                .orElseThrow();
        assertThat(fresh.proposedSchedule().startAt().toInstant())
                .isEqualTo(
                        java.time.OffsetDateTime.parse("2026-09-01T16:00+09:00").toInstant());
    }

    /**
     * "그거 넣지 마"가 앞 턴의 대기 카드를 가리키면 그 카드를 "무시"처럼 거절하고 이 요청이 닫았다고 적는다. 제안도 보기도 없지만 한
     * 일이 있으니 {@code DONE}이고, 잡이 가리킬 제안은 없다. 재시도하지 않는다.
     */
    @Test
    void dismissesAPendingCardAndFinishesDoneWithNothingElse() {
        ScheduleProposal dentist = earlierPendingCard("치과");
        InterpretationJob job = pendingJob("그거 넣지 마");

        readingRunner(answering(DISMISS_FIRST_JSON)).run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(finished.failureReason()).isNull();
        assertThat(finished.interpretationId()).isNull();
        assertThat(views.of(job.id())).isNull();
        assertThat(savedProposals
                        .findByIdAndUserId(dentist.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.REJECTED);
        assertThat(savedProposals.dismissedBy(dentist.id())).contains(job.id());
        assertThat(savedProposals.findDismissedBy(USER_ID, List.of(job.id())).get(job.id()))
                .containsExactly(new DismissedProposal(dentist.id(), "치과"));
        assertThat(published)
                .extracting(InterpretationEvent::type)
                .containsExactly(InterpretationEventType.INTERPRETATION_COMPLETED);
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 닫기와 추가를 섞어 말하면 둘 다 한다 — 잡은 새 제안을 가리키고 옛 카드는 이 요청이 닫았다. */
    @Test
    void dismissesOneCardAndProposesAnotherInTheSameTurn() {
        ScheduleProposal dentist = earlierPendingCard("치과");
        InterpretationJob job = pendingJob("치과는 빼고 안과 넣어줘");

        readingRunner(
                        answering(
                                """
                                {"events":[{"action":"CANCEL","confidence":0.9,"ref":1,"reference":{"scope":"ONE"}},
                                           {"confidence":0.9,"schedule":{"title":"안과","startAt":"2026-09-01T17:00:00+09:00"}}]}
                                """))
                .run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(savedProposals
                        .findByIdAndUserId(finished.interpretationId(), USER_ID)
                        .orElseThrow()
                        .proposedSchedule()
                        .title())
                .isEqualTo("안과");
        assertThat(savedProposals
                        .findByIdAndUserId(dentist.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.REJECTED);
        assertThat(savedProposals.dismissedBy(dentist.id())).contains(job.id());
    }

    /**
     * 번호를 푼 뒤 닫기 전에 사용자가 카드를 수락했으면 닫지 못한다 — 이 턴이 닫은 것이 아니고, 그것뿐이었으면 할 일이 없었던 것이라
     * {@code NO_SCHEDULE}(바꿀 것 없음)이다. 수락한 카드는 그대로다.
     */
    @Test
    void endsWithNothingToChangeWhenTheCardWasAcceptedBeforeItCouldBeDismissed() {
        ScheduleProposal dentist = earlierPendingCard("치과");
        InterpretationJob job = pendingJob("그거 넣지 마");
        rejectProposals = new RejectScheduleProposal(savedProposals) {
            @Override
            public boolean dismiss(UUID userId, UUID proposalId, UUID requestId) {
                savedProposals.compareAndSetStatus(proposalId, userId, ProposalStatus.PENDING, ProposalStatus.ACCEPTED);
                return super.dismiss(userId, proposalId, requestId);
            }
        };

        readingRunner(answering(DISMISS_FIRST_JSON)).run(job.id());

        InterpretationJob finished = jobs.findById(job.id()).orElseThrow();
        assertThat(finished.status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
        assertThat(finished.failureReason()).isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE);
        assertThat(savedProposals
                        .findByIdAndUserId(dentist.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(savedProposals.dismissedBy(dentist.id())).isEmpty();
        assertThat(queue.enqueued()).as("다시 돌려도 할 일이 없다").isEmpty();
    }

    /** 메신저에서 읽은 말은 대화가 아니다 — 앞 턴 없이 읽고 번호 표도 남기지 않는다. */
    @Test
    void readsAMessengerJobWithoutEarlierTurns() {
        pendingJob("앞의 대화");
        InterpretationJob fromMessenger = jobs.save(RoomJobs.single(USER_ID, "slack", "내일 3시 회의", NOW));
        List<String> seen = new ArrayList<>();

        readingRunner(input -> {
                    seen.add(input.earlier());
                    return new ScheduleReader.Reading(SCHEDULE_JSON, "test-model", "test");
                })
                .run(fromMessenger.id());

        assertThat(seen).containsExactly("");
        assertThat(earlierItems.findByJobId(fromMessenger.id())).isEmpty();
    }

    /** 방 묶음은 말마다 가명을 붙여 읽고, 묶음 앞의 말을 문맥으로 곁들인다. */
    @Test
    void readsARoomBundleWithSpeakersAndThePreviousPosts() {
        RoomOrigin origin = RoomJobs.bundleOrigin();
        Instant postedAt = NOW.minus(Duration.ofMinutes(4));
        InterpretationJob bundle = jobs.save(InterpretationJob.fromRoom(
                USER_ID,
                "slack",
                origin,
                List.of(
                        InterpretationMessage.posted("금요일 7시 어때", postedAt, new RoomPost(UUID.randomUUID(), "A")),
                        InterpretationMessage.posted("ㅇㅋ", NOW, new RoomPost(UUID.randomUUID(), "B"))),
                NOW));
        roomContexts.put(
                origin.bundleId(),
                List.of(new SentMessage("주말에 뭐 해요", List.of(), NOW.minus(Duration.ofMinutes(9)), "C")));
        List<ScheduleReader.Input> read = new ArrayList<>();

        readingRunner(recording(read)).run(bundle.id());

        assertThat(read).singleElement().satisfies(input -> {
            assertThat(input.messages())
                    .extracting(ScheduleReader.Message::speaker, ScheduleReader.Message::text)
                    .containsExactly(tuple("A", "금요일 7시 어때"), tuple("B", "ㅇㅋ"));
            assertThat(input.messages().getFirst().saidAt().toInstant()).isEqualTo(postedAt);
            assertThat(input.previous()).singleElement().satisfies(before -> {
                assertThat(before.speaker()).isEqualTo("C");
                assertThat(before.text()).isEqualTo("주말에 뭐 해요");
            });
        });
    }

    /** 묶음 앞의 말을 못 읽어도 묶음은 그대로 읽는다 — 문맥 하나 때문에 재시도로 돌리지 않는다. */
    @Test
    void readsARoomBundleWithoutPreviousPostsWhenTheContextIsUnavailable() {
        InterpretationJob bundle = jobs.save(RoomJobs.single(USER_ID, "slack", "내일 3시 회의", NOW));
        List<ScheduleReader.Input> read = new ArrayList<>();

        readingRunner(recording(read), bundleId -> {
                    throw new IllegalStateException("redis is down");
                })
                .run(bundle.id());

        assertThat(read).singleElement().satisfies(input -> {
            assertThat(input.messages())
                    .singleElement()
                    .extracting(ScheduleReader.Message::speaker)
                    .isEqualTo("A");
            assertThat(input.previous()).isEmpty();
        });
    }

    private static final String DISMISS_FIRST_JSON =
            """
            {"events":[{"action":"CANCEL","confidence":0.9,"ref":1,"reference":{"scope":"ONE"}}]}
            """;

    private static ScheduleReader answering(String json) {
        return input -> new ScheduleReader.Reading(json, "test-model", "test");
    }

    /** 앞 턴에 대기 중인 새 일정 카드 하나를 남긴다 — 대화의 1번이다. */
    private ScheduleProposal earlierPendingCard(String title) {
        InterpretationJob before = jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(
                        null, "내일 3시 " + title, List.of(), List.of(), NOW.minus(Duration.ofMinutes(5)), null),
                false,
                false));
        ScheduleProposal card = savedProposals.save(ScheduleProposal.pending(
                USER_ID,
                null,
                com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType.CREATE,
                List.of(),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "내일 3시 " + title,
                List.of(),
                new com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft(
                        title,
                        java.time.OffsetDateTime.parse("2026-09-01T15:00+09:00"),
                        null,
                        null,
                        null,
                        java.time.OffsetDateTime.parse("2026-09-01T16:00+09:00"),
                        false,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null),
                com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace.unknown()));
        jobs.claim(before.id(), NOW);
        jobs.finishDone(before.id(), card.id(), NOW);
        return card;
    }

    private InterpretationJob pendingJob(String text) {
        return jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, text, List.of(), List.of(), NOW, null),
                false,
                false));
    }

    private RunInterpretationJob runner(String aiResponse) {
        return runner(request -> new AiResponse(aiResponse, "openai/gpt-4.1-mini"));
    }

    private RunInterpretationJob failingRunner() {
        return runner(request -> {
            throw new IllegalStateException("openrouter is down");
        });
    }

    /** 이 클래스는 잡의 상태 전이만 본다. 변경·취소 경로는 여기서 타지 않는다. */
    private static final ConfirmedScheduleMutator NO_MUTATIONS = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("이 테스트는 변경을 만들지 않는다");
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("이 테스트는 취소를 만들지 않는다");
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("이 시험은 하위 작업 제안을 만들지 않는다");
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("이 시험은 하위 작업을 고치지 않는다");
        }
    };

    /** 달력이 비어 있어 중복이 잡히지 않는다. 생성 경로가 이 판정에 걸리지 않는 상태다. */
    private static final DetectDuplicateSchedule NO_DUPLICATES =
            new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10);

    private static final ResolveScheduleTarget NO_TARGETS = new ResolveScheduleTarget(
            (userId, reference, limit) -> List.of(),
            new EmbeddingGateway() {
                @Override
                public String model() {
                    return "unused";
                }

                @Override
                public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
                    throw new AssertionError("후보가 없는데 임베딩을 불렀다");
                }
            },
            Duration.ofDays(7),
            0.6,
            0.7,
            0.1,
            20,
            5,
            5);

    private RunInterpretationJob runner(AiGateway aiGateway) {
        return readingRunner(AnsweringReader.of(aiGateway));
    }

    private RunInterpretationJob readingRunner(ScheduleReader reader) {
        return readingRunner(reader, bundleId -> roomContexts.getOrDefault(bundleId, List.of()));
    }

    private RunInterpretationJob readingRunner(ScheduleReader reader, RoomContextLookup roomContext) {
        ConfirmedScheduleCreator schedules = (proposal, categoryId) -> UUID.randomUUID();
        ScheduleInterpretationService interpretation = new ScheduleInterpretationService(
                reader,
                savedProposals,
                (userId, source, type, confidence, connectionId) -> {
                    reviewedConnections.add(Optional.ofNullable(connectionId));
                    return ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE);
                },
                schedules,
                NO_MUTATIONS,
                NO_TARGETS,
                NO_DUPLICATES,
                userId -> ZoneId.of("Asia/Seoul"),
                new InMemoryScheduleStepsLookup(),
                MAX_EVENTS,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new InMemoryCancelledScheduleArchive(),
                new UndoWindow(java.time.Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
                com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup.NONE,
                new AnswerCalendarView(calendar),
                this::createdOf,
                (userId, kind) -> java.util.Optional.empty());
        return new RunInterpretationJob(
                jobs,
                queue,
                (userId, objectKeys) -> {
                    resolved.add(List.copyOf(objectKeys));
                    return objectKeys.stream()
                            .map(key -> new InterpretationImage(ASSET_ID, URI.create("https://signed.example/" + key)))
                            .toList();
                },
                interpretation,
                published::add,
                new SupersedeRetriedProposals(jobs, new InMemoryScheduleProposals()),
                MAX_ATTEMPTS,
                Clock.fixed(NOW, ZoneOffset.UTC),
                // 이 시험은 분석을 다루지 않는다. 분석 잡이 오면 그 자리에서 터져 드러난다.
                null,
                new PromoteWaitingBundle(jobs, queue, Runnable::run, Clock.fixed(NOW, ZoneOffset.UTC)),
                views,
                new BuildEarlierConversation(
                        jobs,
                        new ConversationWindow(
                                jobs,
                                userId -> ZoneId.of("Asia/Seoul"),
                                Clock.fixed(NOW, ZoneOffset.UTC),
                                Duration.ofHours(1)),
                        new ListRequestProposals(jobs, savedProposals),
                        new ListRequestViews(views, calendar),
                        calendar,
                        this::createdOf,
                        userId -> ZoneId.of("Asia/Seoul")),
                earlierItems,
                rejectProposals,
                roomContext,
                (connectionId, externalRoomId) -> java.util.Optional.of("general"),
                recommendations,
                availableTeams,
                assistantTurns,
                jobAnswers);
    }
}
