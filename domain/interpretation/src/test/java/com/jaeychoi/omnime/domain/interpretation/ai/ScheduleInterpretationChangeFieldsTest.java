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
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ChangeUnclearReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetChangeCheck;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetPickedBy;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;
import com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup;

/**
 * 3단계(3b)에 더한 칸 — 분 단위 이동, 새 제목, 종류 이름, "그거·방금 만든 일정", 회차 범위 — 이 모델의 답에서 어떤 제안이
 * 되는가. 모델은 고정 응답이고 실제 AI를 부르지 않는다. 대상 찾기는 가짜 조회 위에서 실제 판정이 돈다.
 */
class ScheduleInterpretationChangeFieldsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-24T03:00:00Z");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final OffsetDateTime NOW_IN_SEOUL = NOW.atZone(SEOUL).toOffsetDateTime();
    private static final UUID TARGET = UUID.randomUUID();
    private static final UUID EXERCISE = UUID.randomUUID();

    private static final ProposalReviewPolicy AUTOMATIC =
            (userId, source, type, confidence, connectionId) -> ProposalReview.automatic();

    /** 내일 오후 2시 회의. 기간을 말한 요청이면 이것 하나로 정해진다. */
    private static final ScheduleTargetCandidate MEETING = new ScheduleTargetCandidate(
            TARGET,
            "주간 회의",
            null,
            OffsetDateTime.parse("2026-09-25T14:00:00+09:00"),
            InterpretationOrigin.direct(),
            false);

    private static final String TOMORROW_RANGE =
            "\"from\":\"2026-09-25T00:00:00+09:00\",\"to\":\"2026-09-26T00:00:00+09:00\"";

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<UUID> applied = new ArrayList<>();
    private final ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            applied.add(targetId);
            return targetId;
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            applied.add(targetId);
            return targetId;
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("하위 작업을 건드리지 않는다");
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("하위 작업을 건드리지 않는다");
        }
    };
    private final ConfirmedScheduleCreator creator = (proposal, choices) -> UUID.randomUUID();

    private List<ScheduleTargetCandidate> candidates = List.of(MEETING);

    /** 반복 후보의 회차 — 원래 날짜로 찾는다. */
    private final java.util.Map<java.time.LocalDate, ScheduleTargetCandidate.PointedOccurrence> occurrences =
            new java.util.HashMap<>();

    private final RecordingRecent recent = new RecordingRecent();
    private CategoryNameLookup categoryNames =
            (userId, name) -> "운동".equals(name) ? Optional.of(EXERCISE) : Optional.empty();

    // ── 분 단위 이동 ────────────────────────────────────────────────────────────

    @Test
    void readsAMinuteShiftAndNeverAppliesItWithoutAsking() {
        ScheduleProposal proposal = only(interpret(update(TOMORROW_RANGE, "{\"timeShiftMinutes\":30}"), true));

        assertThat(proposal.proposedSchedule().timeShiftMinutes()).isEqualTo(30);
        assertThat(proposal.targetScheduleIds()).containsExactly(TARGET);
        assertThat(proposal.reviewReason())
                .as("새 칸을 쓴 제안은 자동 모드여도 묻는다")
                .isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(applied).isEmpty();
    }

    @Test
    void aPlainClockTimeChangeStillGoesThroughAutomatically() {
        ScheduleProposal proposal = only(interpret(update(TOMORROW_RANGE, "{\"timeOfDay\":\"15:00\"}"), true));

        assertThat(proposal.reviewReason()).as("대조군: 새 칸이 없으면 지금처럼 자동 반영된다").isNull();
        assertThat(applied).containsExactly(TARGET);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"30\"", "30.0", "\" +30 \""})
    void readsAMinuteShiftWrittenLooselyAsThirty(String written) {
        ScheduleProposal proposal =
                only(interpret(update(TOMORROW_RANGE, "{\"timeShiftMinutes\":" + written + "}"), true));

        assertThat(proposal.proposedSchedule().timeShiftMinutes()).isEqualTo(30);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"abc\"", "30.5", "0", "null", "{}", "[30]", "true", "99999"})
    void dropsAMinuteShiftItCannotUseButKeepsTheRestOfTheAnswer(String written) {
        ScheduleProposal proposal = only(
                interpret(update(TOMORROW_RANGE, "{\"timeShiftMinutes\":" + written + ",\"location\":\"강남\"}"), true));

        assertThat(proposal.proposedSchedule().timeShiftMinutes()).isNull();
        assertThat(proposal.proposedSchedule().location()).isEqualTo("강남");
    }

    @Test
    void aMinuteShiftThatCannotBeReadAndNothingElseIsNothingToChange() {
        assertThatThrownBy(() -> interpret(update(TOMORROW_RANGE, "{\"timeShiftMinutes\":\"soon\"}"), true))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
    }

    @Test
    void keepsBothWhenAClockTimeComesWithAMinuteShiftSoTheClockTimeCanWin() {
        ScheduleDraft draft = only(interpret(
                        update(TOMORROW_RANGE, "{\"timeOfDay\":\"15:00\",\"timeShiftMinutes\":30}"), true))
                .proposedSchedule();

        assertThat(draft.timeOfDay()).hasToString("15:00");
        assertThat(draft.shiftsByMinutes()).as("시각을 못 박은 쪽이 이긴다").isFalse();
    }

    @Test
    void dropsAMinuteShiftWhenEveryTargetIsAllDay() {
        candidates = List.of(allDay(TARGET, "휴가"));

        ScheduleProposal proposal =
                only(interpret(update(TOMORROW_RANGE, "{\"timeShiftMinutes\":30,\"location\":\"제주\"}"), true));

        assertThat(proposal.proposedSchedule().timeShiftMinutes()).isNull();
        assertThat(proposal.proposedSchedule().location()).isEqualTo("제주");
    }

    @Test
    void anAllDayTargetWithOnlyAMinuteShiftHasNothingToChange() {
        candidates = List.of(allDay(TARGET, "휴가"));

        assertThatThrownBy(() -> interpret(update(TOMORROW_RANGE, "{\"timeShiftMinutes\":30}"), true))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
    }

    // ── 새 제목 · 종류 ──────────────────────────────────────────────────────────

    @Test
    void readsANewTitleApartFromTheNameThatPointsAtTheEvent() {
        ScheduleProposal proposal =
                only(interpret(updateNamed("치과", "{\"newTitle\":\"스케일링\",\"category\":\"운동\"}"), true));

        ScheduleDraft draft = proposal.proposedSchedule();
        assertThat(draft.title()).as("가리키던 이름은 그대로").isEqualTo("치과");
        assertThat(draft.newTitle()).isEqualTo("스케일링");
        assertThat(draft.categoryId()).isEqualTo(EXERCISE);
        assertThat(draft.unmatchedCategory()).isNull();
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
    }

    @Test
    void keepsTheRestWhenTheCategoryNameMatchesNothing() {
        ScheduleDraft draft = only(interpret(updateNamed("치과", "{\"newTitle\":\"스케일링\",\"category\":\"수영\"}"), true))
                .proposedSchedule();

        assertThat(draft.categoryId()).isNull();
        assertThat(draft.unmatchedCategory()).isEqualTo("수영");
        assertThat(draft.newTitle()).isEqualTo("스케일링");
    }

    @Test
    void anUnmatchedCategoryAloneIsNothingToChange() {
        assertThatThrownBy(() -> interpret(updateNamed("치과", "{\"category\":\"수영\"}"), true))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
    }

    @Test
    void aMatchedCategoryAloneIsAProposal() {
        ScheduleProposal proposal = only(interpret(updateNamed("치과", "{\"category\":\"운동\"}"), true));

        assertThat(proposal.proposedSchedule().categoryId()).isEqualTo(EXERCISE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12", "{}", "[\"스케일링\"]", "\"   \"", "null"})
    void dropsANewTitleThatIsNotText(String written) {
        ScheduleDraft draft = only(interpret(
                        updateNamed("치과", "{\"newTitle\":" + written + ",\"timeOfDay\":\"15:00\"}"), true))
                .proposedSchedule();

        assertThat(draft.newTitle()).isNull();
        assertThat(draft.timeOfDay()).hasToString("15:00");
    }

    @Test
    void oldAppsNeverReceiveARenameOrCategoryOnlyProposal() {
        assertThatThrownBy(() -> interpret(updateNamed("치과", "{\"newTitle\":\"스케일링\",\"category\":\"운동\"}"), false))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
    }

    @Test
    void oldAppsKeepTheOtherChangesWithoutTheRename() {
        ScheduleDraft draft = only(interpret(
                        updateNamed("치과", "{\"newTitle\":\"스케일링\",\"category\":\"운동\",\"timeOfDay\":\"15:00\"}"),
                        false))
                .proposedSchedule();

        assertThat(draft.newTitle()).isNull();
        assertThat(draft.categoryId()).isNull();
        assertThat(draft.unmatchedCategory()).isNull();
        assertThat(draft.timeOfDay()).hasToString("15:00");
    }

    @Test
    void oldAppsNeverReceiveAMinuteShiftOnlyProposal() {
        assertThatThrownBy(() -> interpret(update(TOMORROW_RANGE, "{\"timeShiftMinutes\":30}"), false))
                .as("옛 앱은 분 이동 칸을 몰라 \"바뀌는 것 없음\" 카드를 그린다")
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
    }

    @Test
    void oldAppsKeepTheOtherChangesWithoutTheMinuteShift() {
        ScheduleDraft draft = only(interpret(
                        update(TOMORROW_RANGE, "{\"timeShiftMinutes\":30,\"location\":\"강남\",\"newTitle\":\"스케일링\"}"),
                        false))
                .proposedSchedule();

        assertThat(draft.timeShiftMinutes()).isNull();
        assertThat(draft.newTitle()).isNull();
        assertThat(draft.location()).isEqualTo("강남");
    }

    @Test
    void newAppsReceiveTheMinuteShift() {
        ScheduleDraft draft = only(interpret(update(TOMORROW_RANGE, "{\"timeShiftMinutes\":30}"), true))
                .proposedSchedule();

        assertThat(draft.timeShiftMinutes()).isEqualTo(30);
    }

    // ── "그거 · 방금 만든 일정" ─────────────────────────────────────────────────

    @Test
    void picksTheScheduleAnAiProposalJustTouchedAndAsks() {
        recent.aiApplied = List.of(TARGET);

        ScheduleProposal proposal = only(interpret(updateRecent("{\"timeOfDay\":\"15:00\"}"), true));

        assertThat(proposal.targetScheduleIds()).containsExactly(TARGET);
        assertThat(proposal.targetSearch().pickedBy()).isEqualTo(TargetPickedBy.RECENT_AI);
        assertThat(proposal.reviewReason())
                .as("짚은 대상은 자동 모드여도 확인을 받는다")
                .isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(applied).isEmpty();
        assertThat(proposal.targetSearch().reference().recent())
                .as("다시 찾기도 같은 길로 가게 표시를 남긴다")
                .isTrue();
        assertThat(recent.aiSince).isEqualTo(NOW_IN_SEOUL.minusMinutes(30));
    }

    @Test
    void fallsBackToTheMostRecentlyEditedSchedule() {
        recent.edited = List.of(TARGET);

        ScheduleProposal proposal = only(interpret(updateRecent("{\"timeOfDay\":\"15:00\"}"), true));

        assertThat(proposal.targetScheduleIds()).containsExactly(TARGET);
        assertThat(proposal.targetSearch().pickedBy()).isEqualTo(TargetPickedBy.RECENT_EDIT);
        assertThat(recent.editSince).isEqualTo(NOW_IN_SEOUL.minusDays(1));
    }

    /**
     * 짚은 대상이 반복 계열이고 그 창 안에 이 회차만 바꾼 회차가 있으면 그 회차를 고정한다 — "방금 옮긴 그 회의 3시로"는 다음
     * 회차가 아니라 방금 옮긴 회차다. 변경 제안이라 지운 회차는 빼고 묻는다.
     */
    @Test
    void pinsTheOccurrenceThatWasJustChanged() {
        OffsetDateTime movedStart = OffsetDateTime.parse("2026-10-06T14:00:00+09:00");
        candidates = List.of(new ScheduleTargetCandidate(
                TARGET,
                "주간 회의",
                null,
                OffsetDateTime.parse("2026-09-21T10:00:00+09:00"),
                OffsetDateTime.parse("2026-09-21T11:00:00+09:00"),
                false,
                InterpretationOrigin.direct(),
                true,
                false));
        recent.edited = List.of(TARGET);
        recent.changedOccurrence = java.util.Optional.of(java.time.LocalDate.of(2026, 10, 5));
        occurrences.put(
                java.time.LocalDate.of(2026, 10, 5),
                new ScheduleTargetCandidate.PointedOccurrence(
                        java.time.LocalDate.of(2026, 10, 5), movedStart, movedStart.plusHours(1), false));

        ScheduleProposal proposal = only(interpret(updateRecent("{\"timeOfDay\":\"15:00\"}"), true));

        assertThat(proposal.targetSearch().snapshots().get(TARGET).occurrenceDate())
                .isEqualTo(java.time.LocalDate.of(2026, 10, 5));
        assertThat(proposal.targetSearch().snapshots().get(TARGET).occurrenceStartAt())
                .isEqualTo(movedStart);
        assertThat(recent.includeCancelled).as("변경 제안은 지운 회차를 가리키지 않는다").isFalse();
    }

    @Test
    void saysNothingIsThereWhenNothingWasTouchedRecently() {
        ScheduleProposal proposal = only(interpret(updateRecent("{\"timeOfDay\":\"15:00\"}"), true));

        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.TARGET_NOT_FOUND);
        assertThat(proposal.targetSearch().notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(proposal.targetSearch().pickedBy()).isNull();
    }

    @Test
    void aDateWinsOverTheRecentFlag() {
        recent.aiApplied = List.of(UUID.randomUUID());

        ScheduleProposal proposal = only(interpret(
                "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.95,"
                        + "\"reference\":{\"scope\":\"ONE\",\"recent\":true," + TOMORROW_RANGE + "},"
                        + "\"changes\":{\"timeOfDay\":\"15:00\"}}]}",
                true));

        assertThat(proposal.targetScheduleIds()).containsExactly(TARGET);
        assertThat(proposal.targetSearch().pickedBy()).isNull();
        assertThat(recent.aiSince).as("날짜가 있으면 최근 기록을 보지 않는다").isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"yes\"", "1", "{}", "false"})
    void aRecentFlagThatIsNotTrueLeavesNothingToPointAt(String written) {
        assertThatThrownBy(() -> interpret(
                        "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.95,"
                                + "\"reference\":{\"scope\":\"ONE\",\"recent\":" + written + "},"
                                + "\"changes\":{\"timeOfDay\":\"15:00\"}}]}",
                        true))
                .isInstanceOf(NoScheduleFoundException.class);
    }

    @Test
    void readsTheFlagWrittenAsText() {
        recent.aiApplied = List.of(TARGET);

        ScheduleProposal proposal = only(interpret(
                "{\"events\":[{\"action\":\"CANCEL\",\"confidence\":0.95,"
                        + "\"reference\":{\"scope\":\"ONE\",\"recent\":\"true\"}}]}",
                true));

        assertThat(proposal.targetSearch().pickedBy()).isEqualTo(TargetPickedBy.RECENT_AI);
    }

    // ── 회차 범위 ──────────────────────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {"\"THIS\"", "\"this\"", "\" This \""})
    void readsThisOccurrence(String written) {
        ScheduleProposal proposal = only(interpret(
                "{\"events\":[{\"action\":\"CANCEL\",\"confidence\":0.95,"
                        + "\"reference\":{\"scope\":\"ONE\",\"query\":\"주간 회의\"," + TOMORROW_RANGE
                        + ",\"occurrenceScope\":" + written + "}}]}",
                true));

        assertThat(proposal.targetSearch().reference().occurrenceScope()).isEqualTo(OccurrenceScope.THIS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"SOME\"", "1", "{}", "null"})
    void anOccurrenceScopeItCannotReadIsLeftUnsaid(String written) {
        ScheduleProposal proposal = only(interpret(
                "{\"events\":[{\"action\":\"CANCEL\",\"confidence\":0.95,"
                        + "\"reference\":{\"scope\":\"ONE\",\"query\":\"주간 회의\"," + TOMORROW_RANGE
                        + ",\"occurrenceScope\":" + written + "}}]}",
                true));

        assertThat(proposal.targetSearch().reference().occurrenceScope()).isNull();
        assertThat(proposal.targetScheduleIds()).as("칸 하나 때문에 해석을 버리지 않는다").containsExactly(TARGET);
    }

    @Test
    void anOccurrenceScopeOnAOneOffEventDoesNotStopAutomation() {
        ScheduleProposal proposal = only(interpret(
                "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.95,"
                        + "\"reference\":{\"scope\":\"ONE\"," + TOMORROW_RANGE + ",\"occurrenceScope\":\"THIS\"},"
                        + "\"changes\":{\"timeOfDay\":\"15:00\"}}]}",
                true));

        assertThat(proposal.reviewReason()).as("반복이 아니면 뜻이 없는 칸이다").isNull();
    }

    @Test
    void aRecurringTargetIsAlwaysAsked() {
        candidates = List.of(new ScheduleTargetCandidate(
                TARGET,
                "주간 회의",
                null,
                OffsetDateTime.parse("2026-09-01T10:00:00+09:00"),
                InterpretationOrigin.direct(),
                true));

        ScheduleProposal proposal = only(interpret(
                "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.95,"
                        + "\"reference\":{\"scope\":\"ONE\"," + TOMORROW_RANGE + ",\"occurrenceScope\":\"THIS\"},"
                        + "\"changes\":{\"timeOfDay\":\"15:00\"}}]}",
                true));

        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(proposal.targetSearch().reference().occurrenceScope()).isEqualTo(OccurrenceScope.THIS);
    }

    // ── 변경이 대상에서 애매함(CHANGE_UNCLEAR) ───────────────────────────────────

    /** 자동으로 넣어도 됐을 변경이 대상에서 애매하면 묻고, 까닭을 찾은 사정과 함께 남긴다. */
    @Test
    void anUnclearChangeOnAnOtherwiseAutomaticProposalIsAskedWithItsReason() {
        List<Object> asked = new ArrayList<>();
        changeCheck = (userId, change, targetIds, snapshots, said) -> {
            asked.add(targetIds);
            return Optional.of(ChangeUnclearReason.NO_TIME_GIVEN);
        };

        ScheduleProposal proposal = only(interpret(update(TOMORROW_RANGE, "{\"allDay\":false}"), true));

        assertThat(asked).containsExactly(List.of(TARGET));
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.CHANGE_UNCLEAR);
        assertThat(proposal.targetSearch().changeUnclearReason()).isEqualTo(ChangeUnclearReason.NO_TIME_GIVEN);
        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(applied).isEmpty();
    }

    /** 반복 대상은 언제나 일반 확인(AUTOMATION_MODE)이라 그것은 덮는다 — 그래야 까닭을 카드가 말한다. 모델이 읽은 범위가 넘어간다. */
    @Test
    void anUnclearChangeReplacesTheGenericAskOfARecurringTarget() {
        candidates = List.of(new ScheduleTargetCandidate(
                TARGET,
                "주간 회의",
                null,
                OffsetDateTime.parse("2026-09-01T10:00:00+09:00"),
                InterpretationOrigin.direct(),
                true));
        List<OccurrenceScope> said = new ArrayList<>();
        changeCheck = (userId, change, targetIds, snapshots, scope) -> {
            said.add(scope);
            return Optional.of(ChangeUnclearReason.SERIES_DATE_FIXED);
        };

        ScheduleProposal proposal = only(interpret(
                "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.95,"
                        + "\"reference\":{\"scope\":\"ONE\"," + TOMORROW_RANGE + ",\"occurrenceScope\":\"ALL\"},"
                        + "\"changes\":{\"date\":\"2026-10-05\"}}]}",
                true));

        assertThat(said).containsExactly(OccurrenceScope.ALL);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.CHANGE_UNCLEAR);
        assertThat(proposal.targetSearch().changeUnclearReason()).isEqualTo(ChangeUnclearReason.SERIES_DATE_FIXED);
    }

    /** 더 구체적인 까닭(여기서는 신뢰도 미달)은 덮지 않는다 — 애매함은 보지도 않는다. */
    @Test
    void aStrongerReasonIsNotOverwritten() {
        reviewPolicy = (userId, source, type, confidence, connectionId) ->
                ProposalReview.requiring(ProposalReviewReason.BELOW_CONFIDENCE);
        changeCheck = (userId, change, targetIds, snapshots, said) -> {
            throw new AssertionError("묻는 까닭이 이미 있으면 보지 않는다");
        };

        ScheduleProposal proposal = only(interpret(update(TOMORROW_RANGE, "{\"allDay\":false}"), true));

        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
        assertThat(proposal.targetSearch().changeUnclearReason()).isNull();
    }

    /** 애매하지 않으면 지금처럼 자동으로 넣는다. */
    @Test
    void aClearChangeStillGoesThroughAutomatically() {
        changeCheck = (userId, change, targetIds, snapshots, said) -> Optional.empty();

        ScheduleProposal proposal = only(interpret(update(TOMORROW_RANGE, "{\"timeOfDay\":\"15:00\"}"), true));

        assertThat(proposal.reviewReason()).isNull();
        assertThat(applied).containsExactly(TARGET);
    }

    // ── 돕는 것 ────────────────────────────────────────────────────────────────

    private ProposalReviewPolicy reviewPolicy = AUTOMATIC;
    private TargetChangeCheck changeCheck = TargetChangeCheck.NONE;

    private List<ScheduleProposal> interpret(String answer, boolean acceptsRenames) {
        ScheduleInterpretationService service = new ScheduleInterpretationService(
                AnsweringReader.of(request -> new AiResponse(answer, "test-model")),
                proposals,
                reviewPolicy,
                creator,
                mutations,
                resolver(),
                new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10),
                userId -> SEOUL,
                new InMemoryScheduleStepsLookup(),
                3,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new InMemoryCancelledScheduleArchive(),
                new UndoWindow(Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
                categoryNames,
                new AnswerCalendarView(new FixedCalendarViewLookup()),
                (userId, proposalIds) -> Map.of(),
                (userId, kind) -> java.util.Optional.empty(),
                ItineraryCourses.NONE,
                changeCheck);
        return service.interpret(
                        USER_ID,
                        List.of(new SentMessage("입력", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        acceptsRenames,
                        EarlierConversation.none(),
                        List.of())
                .proposals();
    }

    /** 가짜 조회 위의 실제 판정. 이름이 있으면 임베딩이 필요하므로 이름 그대로 1.0을 주는 가짜를 쓴다. */
    private ResolveScheduleTarget resolver() {
        ScheduleTargetFinder finder = new ScheduleTargetFinder() {
            @Override
            public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
                return candidates;
            }

            @Override
            public List<ScheduleTargetCandidate> findCandidatesByIds(
                    UUID userId, ScheduleReference reference, List<UUID> scheduleIds) {
                return scheduleIds.stream()
                        .flatMap(id -> candidates.stream()
                                .filter(candidate -> candidate.scheduleId().equals(id)))
                        .toList();
            }

            @Override
            public java.util.Optional<ScheduleTargetCandidate.PointedOccurrence> occurrenceOf(
                    UUID userId, UUID scheduleId, java.time.LocalDate date) {
                return java.util.Optional.ofNullable(occurrences.get(date));
            }
        };
        return new ResolveScheduleTarget(
                finder,
                new SameVectorEmbeddings(),
                Duration.ofDays(7),
                0.6,
                0.7,
                0.1,
                20,
                5,
                5,
                0.35,
                3,
                3,
                0.1,
                BlockedTargetLookup.NONE,
                0.88,
                0,
                0,
                recent,
                Duration.ofMinutes(30),
                Duration.ofDays(1));
    }

    private static String update(String range, String changes) {
        return "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.95," + "\"reference\":{\"scope\":\"ONE\"," + range
                + "},\"changes\":" + changes + "}]}";
    }

    private static String updateNamed(String query, String changes) {
        return "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.95,"
                + "\"reference\":{\"scope\":\"ONE\",\"query\":\"" + query + "\"," + TOMORROW_RANGE + "},"
                + "\"changes\":" + changes + "}]}";
    }

    private static String updateRecent(String changes) {
        return "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.95,"
                + "\"reference\":{\"scope\":\"ONE\",\"recent\":true},\"changes\":" + changes + "}]}";
    }

    private static ScheduleTargetCandidate allDay(UUID id, String title) {
        OffsetDateTime start = OffsetDateTime.parse("2026-09-25T00:00:00+09:00");
        return new ScheduleTargetCandidate(
                id, title, null, start, start.plusDays(1), true, InterpretationOrigin.direct(), false, false);
    }

    private static ScheduleProposal only(List<ScheduleProposal> results) {
        assertThat(results).hasSize(1);
        return results.getFirst();
    }

    /** 최근 기록. 무엇을 언제부터 물었는지 남긴다. */
    private static final class RecordingRecent implements RecentScheduleLookup {

        private List<UUID> aiApplied = List.of();
        private List<UUID> edited = List.of();
        private java.util.Optional<java.time.LocalDate> changedOccurrence = java.util.Optional.empty();
        private Boolean includeCancelled;
        private OffsetDateTime aiSince;
        private OffsetDateTime editSince;

        @Override
        public List<UUID> appliedByAiSince(UUID userId, InterpretationOrigin origin, OffsetDateTime since) {
            aiSince = since;
            return aiApplied;
        }

        @Override
        public List<UUID> changedSince(UUID userId, OffsetDateTime since) {
            editSince = since;
            return edited;
        }

        @Override
        public java.util.Optional<java.time.LocalDate> occurrenceChangedSince(
                UUID userId, UUID scheduleId, OffsetDateTime since, boolean includeCancelled) {
            this.includeCancelled = includeCancelled;
            return changedOccurrence;
        }
    }

    /** 모든 글에 같은 벡터 — 이름이 있는 요청에서 후보 하나가 곧장 정해지게 한다(유사도 1.0). */
    private static final class SameVectorEmbeddings implements EmbeddingGateway {

        @Override
        public String model() {
            return "same-vector";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            return texts.stream().map(text -> List.of(1f, 0f)).toList();
        }
    }
}
