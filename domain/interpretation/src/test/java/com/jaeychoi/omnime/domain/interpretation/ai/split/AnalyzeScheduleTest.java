package com.jaeychoi.omnime.domain.interpretation.ai.split;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.DetectDuplicateSchedule;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;
import com.jaeychoi.omnime.domain.interpretation.ai.ResolveScheduleTarget;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetFinder;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;
import com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup;

/**
 * 분석의 답이 어떤 제안이 되는가 — 대상은 <b>찾지 않고</b> 분석한 일정 하나로 못 박히고(하위 작업·변경), 새 일정은 그대로 새
 * 일정이 되고, 자동 모드여도 언제나 묻는다. 일정이 사라졌으면 모델을 부르지 않는다.
 */
class AnalyzeScheduleTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID SCHEDULE_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-28T01:00:00Z");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static final AnalyzedSchedule MEETING = new AnalyzedSchedule(
            "고객사 미팅",
            OffsetDateTime.parse("2026-09-24T15:00+09:00"),
            OffsetDateTime.parse("2026-09-24T16:00+09:00"),
            false,
            "TODO",
            null,
            null,
            List.of(),
            10,
            true,
            true);

    /** 자동 모드. 분석은 그래도 묻는다. */
    private static final ProposalReviewPolicy AUTOMATIC =
            (userId, source, type, confidence, connectionId) -> ProposalReview.automatic();

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<AiRequest> asked = new ArrayList<>();
    private final List<UUID> writableAsked = new ArrayList<>();
    private boolean todo = true;
    private final InMemoryScheduleStepsLookup stepsLookup = new InMemoryScheduleStepsLookup();
    private boolean writable = true;

    /** 찾기(조건 조회·임베딩)를 부르면 실패한다 — 정해 둔 대상은 찾지 않는다. */
    private final ScheduleTargetFinder finder = new ScheduleTargetFinder() {
        @Override
        public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
            throw new AssertionError("정해 둔 대상은 찾지 않는다");
        }

        @Override
        public Optional<WritableTarget> findWritable(UUID userId, ScheduleReference reference) {
            writableAsked.add(reference.scheduleId());
            if (!writable) {
                return Optional.empty();
            }
            return Optional.of(new WritableTarget(
                    new ScheduleTargetCandidate(
                            reference.scheduleId(),
                            "고객사 미팅",
                            null,
                            MEETING.startAt(),
                            MEETING.endAt(),
                            false,
                            null,
                            false,
                            false),
                    todo));
        }
    };

    private final ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("묻지 않고 반영하지 않는다");
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("묻지 않고 반영하지 않는다");
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("묻지 않고 반영하지 않는다");
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("묻지 않고 반영하지 않는다");
        }
    };

    @Test
    void pinsStepsAndEditsToTheAnalyzedScheduleWithoutSearching() {
        List<ScheduleProposal> created = analyze(
                """
                {"suggestions":[
                  {"type":"STEPS","confidence":0.8,"steps":["A사 견적 다시 보내기","발표 자료 준비"]},
                  {"type":"EDIT","confidence":0.9,"set":{"newTitle":"A사 미팅"}}]}
                """);

        assertThat(created).hasSize(2);
        ScheduleProposal steps = created.get(0);
        assertThat(steps.type()).isEqualTo(ProposalType.ADD_STEPS);
        assertThat(steps.targetScheduleIds()).containsExactly(SCHEDULE_ID);
        assertThat(steps.proposedSteps()).containsExactly("A사 견적 다시 보내기", "발표 자료 준비");
        ScheduleProposal edit = created.get(1);
        assertThat(edit.type()).isEqualTo(ProposalType.UPDATE);
        assertThat(edit.targetScheduleIds()).containsExactly(SCHEDULE_ID);
        assertThat(edit.proposedSchedule().newTitle()).isEqualTo("A사 미팅");
        assertThat(edit.targetSearch().reference().scheduleId())
                .as("다시 찾기도 같은 일정을 본다")
                .isEqualTo(SCHEDULE_ID);
        assertThat(writableAsked).containsExactly(SCHEDULE_ID, SCHEDULE_ID);
    }

    @Test
    void turnsAnotherEventInTheNotesIntoANewSchedule() {
        ScheduleProposal created = analyze(
                        """
                {"suggestions":[{"type":"NEW","confidence":0.6,"item":{"kind":"PLAIN","title":"고객사 미팅",
                  "startAt":"2026-10-08T15:00+09:00","endAt":"2026-10-08T16:00+09:00"}}]}
                """)
                .getFirst();

        assertThat(created.type()).isEqualTo(ProposalType.CREATE);
        assertThat(created.targetScheduleIds()).isEmpty();
        assertThat(created.proposedSchedule().startAt()).isEqualTo(OffsetDateTime.parse("2026-10-08T15:00+09:00"));
        assertThat(created.originalMessage()).isEqualTo("A사 견적. 다음 미팅은 2주 뒤");
    }

    /** 사용자가 눌러 부른 것이라 나오는 것을 언제나 보여 준다 — 자동 모드여도 반영하지 않는다. */
    @Test
    void alwaysAsksEvenInAutomaticMode() {
        List<ScheduleProposal> created = analyze(
                """
                {"suggestions":[
                  {"type":"STEPS","confidence":0.99,"steps":["견적"]},
                  {"type":"NEW","confidence":0.99,"item":{"kind":"PLAIN","title":"후속 미팅",
                    "startAt":"2026-10-08T15:00+09:00"}}]}
                """);

        assertThat(created).allSatisfy(proposal -> {
            assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
            assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        });
    }

    /**
     * 할 일인지는 <b>일정</b>이 정한다(소유자의 종류) — 부른 사람에게 할 일 카테고리가 없어도 된다. 함께 편집하는 사람이 소유자의 할 일
     * 일정을 분석한 경우다.
     */
    @Test
    void offersStepsOnATodoEvenWhenTheCallerHasNoTodoCategory() {
        stepsLookup.withoutTodoCategory();

        ScheduleProposal steps = analyze(
                        "{\"suggestions\":[{\"type\":\"STEPS\",\"confidence\":0.8,\"steps\":[\"견적\"]}]}")
                .getFirst();

        assertThat(steps.type()).isEqualTo(ProposalType.ADD_STEPS);
        assertThat(steps.targetScheduleIds()).containsExactly(SCHEDULE_ID);
    }

    /** 하위 작업은 할 일 종류에서만 보인다. 그 일정을 비슷한 일정으로 싣고 종류를 바꾼 뒤 고르게 한다 — 평소 흐름과 같다. */
    @Test
    void offersTheScheduleToRetypeWhenItIsNotATodo() {
        todo = false;

        ScheduleProposal steps = analyze(
                        "{\"suggestions\":[{\"type\":\"STEPS\",\"confidence\":0.8,\"steps\":[\"견적\"]}]}")
                .getFirst();

        assertThat(steps.targetScheduleIds()).isEmpty();
        assertThat(steps.targetSearch().notFoundReason()).isEqualTo(TargetNotFoundReason.NOT_A_TODO);
        assertThat(steps.targetSearch().weakCandidateIds()).containsExactly(SCHEDULE_ID);
    }

    /** 고칠 자리를 잃은 일정은 대상이 되지 않는다. 남의 일정이 있는지 알려 주지 않도록 "없다"로만 남는다. */
    @Test
    void neverTargetsAScheduleTheCallerCannotWrite() {
        writable = false;

        ScheduleProposal edit = analyze(
                        "{\"suggestions\":[{\"type\":\"EDIT\",\"confidence\":0.9,\"set\":{\"location\":\"판교\"}}]}")
                .getFirst();

        assertThat(edit.targetScheduleIds()).isEmpty();
        assertThat(edit.targetSearch().notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
    }

    /** 내밀 것이 없었다. 분석에서 "일정 얘기가 아니었다"는 성립하지 않는다. */
    @Test
    void endsWithNothingToChangeWhenThereIsNothingToSuggest() {
        assertThatThrownBy(() -> analyze("{\"suggestions\":[]}"))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
    }

    /** 요청과 워커 사이에 일정이 지워졌다(잡의 대상이 비었거나 더는 읽히지 않는다). 모델을 부르지 않는다. */
    /** 반복으로 바꾸기 — 바꿀 새 주기가 변경 제안의 주기 칸에 실린다. 반복 없음은 "그대로"라 고칠 것이 아니다. */
    @Test
    void offersARepeatForAChallengeThatDoesNotRepeat() {
        AnalyzedSchedule running = new AnalyzedSchedule(
                "주 3회 헬스",
                OffsetDateTime.parse("2026-09-28T19:00+09:00"),
                OffsetDateTime.parse("2026-09-28T20:00+09:00"),
                false,
                "CHALLENGE",
                null,
                null,
                List.of(),
                0,
                true,
                true);
        this.answer =
                """
                {"suggestions":[{"type":"EDIT","confidence":0.8,"set":{"recurrence":"WEEKLY",
                  "recurrenceWeekdays":[1,3,5],"recurrenceEndAt":"2026-10-31"}}]}
                """;

        List<ScheduleProposal> created =
                analyzer((userId, scheduleId) -> Optional.of(running)).analyze(USER_ID, SCHEDULE_ID, null, NOW);

        assertThat(created).hasSize(1);
        ScheduleProposal edit = created.getFirst();
        assertThat(edit.type()).isEqualTo(ProposalType.UPDATE);
        assertThat(edit.targetScheduleIds()).containsExactly(SCHEDULE_ID);
        assertThat(edit.proposedSchedule().recurrence()).isEqualTo(DraftRecurrence.WEEKLY);
        assertThat(edit.proposedSchedule().recurrenceWeekdays()).containsExactly(1, 3, 5);
        assertThat(edit.proposedSchedule().recurrenceEndAt()).isEqualTo(OffsetDateTime.parse("2026-10-31T23:59+09:00"));
        assertThat(edit.proposedSchedule().touchesTime()).as("시각은 그대로").isFalse();
    }

    @Test
    void doesNotCallTheModelWhenTheScheduleIsGone() {
        AnalyzeSchedule gone = analyzer((userId, scheduleId) -> Optional.empty());

        assertThatThrownBy(() -> gone.analyze(USER_ID, SCHEDULE_ID, "메모", NOW))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
        assertThatThrownBy(() ->
                        analyzer((userId, scheduleId) -> Optional.of(MEETING)).analyze(USER_ID, null, "메모", NOW))
                .isInstanceOf(NoScheduleFoundException.class);
        assertThat(asked).isEmpty();
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .isEmpty();
    }

    private String answer = "{\"suggestions\":[]}";

    private List<ScheduleProposal> analyze(String answer) {
        this.answer = answer;
        return analyzer((userId, scheduleId) -> Optional.of(MEETING))
                .analyze(USER_ID, SCHEDULE_ID, "A사 견적. 다음 미팅은 2주 뒤", NOW);
    }

    private AnalyzeSchedule analyzer(AnalyzedScheduleLookup schedules) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        ScheduleInterpretationService service = new ScheduleInterpretationService(
                input -> {
                    throw new AssertionError("분석은 해석 리더를 쓰지 않는다");
                },
                proposals,
                AUTOMATIC,
                (proposal, choices) -> UUID.randomUUID(),
                mutations,
                new ResolveScheduleTarget(finder, new NoEmbeddings(), Duration.ofDays(7), 0.6, 0.7, 0.1, 20, 5, 5),
                new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10),
                userId -> SEOUL,
                stepsLookup,
                3,
                clock,
                new InMemoryCancelledScheduleArchive(),
                new UndoWindow(Duration.ofDays(7), clock),
                com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup.NONE,
                new AnswerCalendarView(new FixedCalendarViewLookup()),
                (userId, proposalIds) -> Map.of(),
                (userId, kind) -> java.util.Optional.empty());
        ScheduleAnalysisReader reader = new ScheduleAnalysisReader(
                request -> {
                    asked.add(request);
                    return new AiResponse(answer, "test-model");
                },
                3,
                10);
        return new AnalyzeSchedule(schedules, reader, service, userId -> SEOUL);
    }

    private static final class NoEmbeddings implements EmbeddingGateway {
        @Override
        public String model() {
            return "unused";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            throw new AssertionError("정해 둔 대상은 임베딩을 부르지 않는다");
        }
    }
}
