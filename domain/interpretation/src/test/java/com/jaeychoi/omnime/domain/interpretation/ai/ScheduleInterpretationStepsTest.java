package com.jaeychoi.omnime.domain.interpretation.ai;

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
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepRename;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;
import com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup;

/**
 * 말·글로 하위 작업을 더하고 고치는 해석. 대상 찾기와 모델은 가짜이고, 보는 것은 <b>모델의 답이 어떤 제안이
 * 되는가</b>다 — 지금 목록에 비춰 줄을 찾고, 자리를 재고, 옛 앱과 담을 곳 없는 사람을 거르는지.
 */
class ScheduleInterpretationStepsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-23T00:00:00Z");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID TARGET = UUID.randomUUID();

    private static final ProposalReviewPolicy ALWAYS_CONFIRM = (userId, source, type, confidence, connectionId) ->
            ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE);
    private static final ProposalReviewPolicy AUTOMATIC =
            (userId, source, type, confidence, connectionId) -> ProposalReview.automatic();

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final InMemoryScheduleStepsLookup steps = new InMemoryScheduleStepsLookup();
    private final List<String> applied = new ArrayList<>();

    private final ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("일정을 바꾸지 않는다");
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("일정을 지우지 않는다");
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            applied.add("add");
            return targetId;
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            applied.add("edit");
            return targetId;
        }
    };

    private final ConfirmedScheduleCreator creator = (proposal, choices) -> UUID.randomUUID();

    @Test
    void addingOnlyBecomesTheCardOldAppsAlreadyDraw() {
        steps.withSteps(TARGET, List.of(new StepLine("자료조사", true)));

        ScheduleProposal proposal = only(interpret(stepsAnswer("{\"add\":[\"리허설\"]}"), ALWAYS_CONFIRM, true));

        assertThat(proposal.type()).isEqualTo(ProposalType.ADD_STEPS);
        assertThat(proposal.proposedSteps()).containsExactly("리허설");
        assertThat(proposal.targetScheduleIds()).containsExactly(TARGET);
        assertThat(proposal.stepRoom()).as("자리가 넉넉하면 고를 것이 없다").isNull();
    }

    /** 모델은 목록을 못 보고 사용자가 한 말만 넘긴다. 실제 줄은 서버가 찾아 제목으로 바꿔 둔다. */
    @Test
    void findsTheRealLinesTheUserMeant() {
        steps.withSteps(
                TARGET,
                List.of(new StepLine("빨래 개기", false), new StepLine("슬라이드", false), new StepLine("자료조사", false)));

        ScheduleProposal proposal = only(interpret(
                stepsAnswer("{\"rename\":[{\"from\":\"슬라이드\",\"to\":\"슬라이드 초안\"}],"
                        + "\"remove\":[\"빨래\"],\"check\":[\"자료 조사\"]}"),
                ALWAYS_CONFIRM,
                true));

        assertThat(proposal.type()).isEqualTo(ProposalType.EDIT_STEPS);
        assertThat(proposal.stepEdits().renames()).containsExactly(new StepRename("슬라이드", "슬라이드 초안"));
        assertThat(proposal.stepEdits().removals()).containsExactly("빨래 개기");
        assertThat(proposal.stepEdits().checks()).as("띄어쓰기가 달라도 같은 줄이다").containsExactly("자료조사");
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
    }

    /** 일부만 조용히 반영되면 나머지가 왜 안 됐는지 모른다. 찾은 것만 담고 사용자가 보게 한다. */
    @Test
    void asksWhenSomeLinesCannotBeFound() {
        steps.withSteps(TARGET, List.of(new StepLine("빨래 개기", false), new StepLine("빨래 널기", false)));

        ScheduleProposal proposal =
                only(interpret(stepsAnswer("{\"add\":[\"리허설\"],\"remove\":[\"빨래\"]}"), AUTOMATIC, true));

        assertThat(proposal.status()).as("자동 모드여도 묻는다").isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.STEPS_UNMATCHED);
        assertThat(proposal.stepEdits().removals()).as("둘 다 걸리는 말로는 고르지 않는다").isEmpty();
        assertThat(proposal.type()).as("찾은 고칠 것이 없으면 더하기로 남는다").isEqualTo(ProposalType.ADD_STEPS);
    }

    /** 옛 앱은 모르는 제안을 빈 새 일정으로 읽고 목록에서 빼서, 제안이 영원히 대기로 남는다. */
    @Test
    void oldAppsGetNoStepProposals() {
        steps.withSteps(TARGET, List.of());

        assertThatThrownBy(() -> interpret(stepsAnswer("{\"add\":[\"리허설\"]}"), ALWAYS_CONFIRM, false))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .isEmpty();
    }

    @Test
    void tellsWhenThereIsNoTodoCategoryToHoldSteps() {
        steps.withoutTodoCategory();

        assertThatThrownBy(() -> interpret(stepsAnswer("{\"add\":[\"리허설\"]}"), ALWAYS_CONFIRM, true))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NO_TODO_CATEGORY));
    }

    @Test
    void tellsWhenTheScheduleIsAlreadyFull() {
        steps.withMaxSteps(3).withSteps(TARGET, lines(3));

        assertThatThrownBy(() -> interpret(stepsAnswer("{\"add\":[\"리허설\"]}"), ALWAYS_CONFIRM, true))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.STEPS_FULL));
    }

    /** 앞에서부터 자르면 정작 넣고 싶던 줄이 빠질 수 있다. 남은 자리를 알리고 사용자가 고른다. */
    @Test
    void letsTheUserPickWhenRoomIsShort() {
        steps.withMaxSteps(10).withSteps(TARGET, lines(8));

        ScheduleProposal proposal =
                only(interpret(stepsAnswer("{\"add\":[\"리허설\",\"발표문\",\"질문 예상\"]}"), AUTOMATIC, true));

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.STEP_ROOM_SHORT);
        assertThat(proposal.stepRoom()).isEqualTo(2);
        assertThat(proposal.proposedSteps()).as("고를 수 있게 전부 내민다").hasSize(3);
    }

    /** 자리는 <b>일정 소유자의 요금제</b>로 잰다 — 함께 편집하는 사람이 불러도 하위 작업은 소유자의 일정에 붙는다. */
    @Test
    void measuresRoomByTheSchedulesOwnerNotTheCaller() {
        steps.withMaxSteps(10).withMaxStepsOn(TARGET, 3).withSteps(TARGET, lines(2));

        ScheduleProposal proposal = only(interpret(stepsAnswer("{\"add\":[\"리허설\",\"발표문\"]}"), AUTOMATIC, true));

        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.STEP_ROOM_SHORT);
        assertThat(proposal.stepRoom()).isEqualTo(1);
    }

    /** 지우는 줄만큼 자리가 난다. "빨래 지우고 리허설 추가"는 꽉 찬 목록에서도 된다. */
    @Test
    void removingMakesRoomForAdding() {
        steps.withMaxSteps(3)
                .withSteps(
                        TARGET,
                        List.of(new StepLine("빨래", false), new StepLine("청소", false), new StepLine("장보기", false)));

        ScheduleProposal proposal =
                only(interpret(stepsAnswer("{\"add\":[\"리허설\"],\"remove\":[\"빨래\"]}"), ALWAYS_CONFIRM, true));

        assertThat(proposal.stepRoom()).isNull();
        assertThat(proposal.proposedSteps()).containsExactly("리허설");
    }

    @Test
    void appliesRightAwayUnderTheUpdateRuleAndKeepsWhatWasThere() {
        List<StepLine> before = List.of(new StepLine("자료조사", true));
        steps.withSteps(TARGET, before);

        ScheduleProposal proposal = only(interpret(stepsAnswer("{\"add\":[\"리허설\"]}"), AUTOMATIC, true));

        assertThat(proposal.status()).isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(applied).containsExactly("add");
        assertThat(proposal.stepsBefore()).as("되돌리기의 재료").isEqualTo(before);
    }

    /** 무료 한도를 넘는 조각은 버리지 않고 메모로 보낸다. */
    @Test
    void newScheduleKeepsStepsUpToTheLimitAndNotesTheRest() {
        steps.withMaxSteps(10);
        String pieces = IntStream.rangeClosed(1, 12)
                .mapToObj(index -> "\"조각 " + index + "\"")
                .reduce((a, b) -> a + "," + b)
                .orElseThrow();

        ScheduleProposal proposal = only(interpret(createAnswer(pieces), ALWAYS_CONFIRM, true));

        assertThat(proposal.proposedSteps()).hasSize(10).startsWith("조각 1");
        assertThat(proposal.stepsMovedToNote()).isEqualTo(2);
        assertThat(proposal.proposedSchedule().description()).contains("☐ 조각 11", "☐ 조각 12");
    }

    @Test
    void newScheduleNotesEveryStepWhenNothingCanHoldThem() {
        steps.withoutTodoCategory();

        ScheduleProposal proposal = only(interpret(createAnswer("\"자료조사\",\"리허설\""), ALWAYS_CONFIRM, true));

        assertThat(proposal.type()).isEqualTo(ProposalType.CREATE);
        assertThat(proposal.proposedSteps()).isEmpty();
        assertThat(proposal.stepsMovedToNote()).isEqualTo(2);
        assertThat(proposal.proposedSchedule().description()).contains("☐ 자료조사", "☐ 리허설");
    }

    private List<ScheduleProposal> interpret(String answer, ProposalReviewPolicy policy, boolean acceptsStepEdits) {
        ScheduleInterpretationService service = new ScheduleInterpretationService(
                AnsweringReader.of(request -> new AiResponse(answer, "test-model")),
                proposals,
                policy,
                creator,
                mutations,
                oneTargetTomorrow(),
                new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10),
                userId -> SEOUL,
                steps,
                3,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new InMemoryCancelledScheduleArchive(),
                new UndoWindow(java.time.Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
                com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup.NONE,
                new AnswerCalendarView(new FixedCalendarViewLookup()),
                (userId, proposalIds) -> Map.of(),
                (userId, kind) -> java.util.Optional.empty());
        return service.interpret(
                        USER_ID,
                        List.of(new SentMessage("입력", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        acceptsStepEdits,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();
    }

    /** 이름 없이 "내일 일정"만 가리킨다. 내일 일정이 하나라 그것으로 정해진다. */
    private static String stepsAnswer(String stepChanges) {
        return "{\"events\":[{\"action\":\"STEPS\",\"confidence\":0.95,"
                + "\"reference\":{\"scope\":\"ONE\",\"from\":\"2026-09-24T00:00:00+09:00\","
                + "\"to\":\"2026-09-25T00:00:00+09:00\"},"
                + "\"stepChanges\":" + stepChanges + "}],\"truncated\":false}";
    }

    private static String createAnswer(String stepsJson) {
        return "{\"events\":[{\"action\":\"CREATE\",\"confidence\":0.95,"
                + "\"schedule\":{\"title\":\"발표 준비\",\"startAt\":\"2026-09-26T00:00:00+09:00\","
                + "\"allDay\":true,\"kind\":\"TODO\",\"steps\":[" + stepsJson + "]}}],\"truncated\":false}";
    }

    private static ResolveScheduleTarget oneTargetTomorrow() {
        ScheduleTargetCandidate candidate = new ScheduleTargetCandidate(
                TARGET, "발표 준비", null, OffsetDateTime.parse("2026-09-24T10:00:00+09:00"), null, false);
        return new ResolveScheduleTarget(
                (userId, reference, limit) -> List.of(candidate),
                new EmbeddingGateway() {
                    @Override
                    public String model() {
                        return "unused";
                    }

                    @Override
                    public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
                        throw new AssertionError("검색어가 없어 임베딩을 부르지 않는다");
                    }
                },
                Duration.ofDays(7),
                0.6,
                0.7,
                0.1,
                20,
                5,
                5);
    }

    private static List<StepLine> lines(int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> new StepLine("줄 " + index, false))
                .toList();
    }

    private static ScheduleProposal only(List<ScheduleProposal> results) {
        assertThat(results).hasSize(1);
        return results.getFirst();
    }
}
