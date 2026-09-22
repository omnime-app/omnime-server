package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 초안이 모순된 값을 그대로 들고 있지 않게 하는 규칙들. 모델이 잘못 읽은 값 하나가 확정 일정에서
 * 예외가 되거나 달력에서 이상하게 그려지는 것을 여기서 막는다.
 */
class ScheduleDraftTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00+09:00");

    /**
     * 반복과 기간은 지시문이 가르는 두 모양이고 한 건이 동시에 가질 수 없다. WEEKLY인데 종료가 사흘
     * 뒤면 회차가 겹쳐 달력에 계속 켜져 있는 막대가 된다 — 둘 중 하나를 잘못 읽은 것이다.
     */
    @Test
    void dropsTheRecurrenceWhenTheEventAlsoSpansSeveralDays() {
        ScheduleDraft draft = draft(DraftRecurrence.WEEKLY, START_AT.plusDays(3), START_AT.plusMonths(6));

        assertThat(draft.recurrence()).isEqualTo(DraftRecurrence.NONE);
        assertThat(draft.recurrenceEndAt()).as("반복이 사라지면 반복 종료도 남을 자리가 없다").isNull();
    }

    /** 버리는 쪽은 반복이다. 시작·종료는 입력에 적혀 있어 사용자가 눈으로 확인할 수 있는 사실이다. */
    @Test
    void keepsTheConcreteTimesItWasGiven() {
        ScheduleDraft draft = draft(DraftRecurrence.MONTHLY, START_AT.plusDays(2), null);

        assertThat(draft.startAt()).isEqualTo(START_AT);
        assertThat(draft.endAt()).isEqualTo(START_AT.plusDays(2));
    }

    @Test
    void keepsARepeatThatFitsInsideOneDay() {
        ScheduleDraft draft = draft(DraftRecurrence.WEEKLY, START_AT.plusHours(2), null);

        assertThat(draft.recurrence()).isEqualTo(DraftRecurrence.WEEKLY);
    }

    /** 종일 일정이 정확히 24시간으로 오는 일이 흔하다. 그것까지 걸면 멀쩡한 "매일 종일"이 망가진다. */
    @Test
    void keepsADailyRepeatThatIsExactlyOneDayLong() {
        ScheduleDraft draft = draft(DraftRecurrence.DAILY, START_AT.plusDays(1), null);

        assertThat(draft.recurrence()).isEqualTo(DraftRecurrence.DAILY);
    }

    /** 종료 시각이 없으면 기간이 없는 것이다. 반복을 뺏을 근거도 없다. */
    @Test
    void keepsARepeatWithNoEndAt() {
        ScheduleDraft draft = draft(DraftRecurrence.WEEKLY, null, null);

        assertThat(draft.recurrence()).isEqualTo(DraftRecurrence.WEEKLY);
    }

    /**
     * 날짜만 말한 변경도 제안이 된다. 예전에는 {@code startAt}이 없으면 통째로 버려져서 "10일 뒤로
     * 미뤄줘"류 입력이 전부 빈손으로 끝났다 — 시각은 대상 일정이 알고 있어 초안이 몰라도 된다.
     */
    @Test
    void anUpdateThatOnlyNamesADateIsAProposal() {
        assertThat(moving(null, LocalDate.of(2026, 9, 13)).describesSchedule(ProposalType.UPDATE))
                .isTrue();
    }

    @Test
    void anUpdateThatNamesAClockTimeIsAProposal() {
        assertThat(moving(START_AT, null).describesSchedule(ProposalType.UPDATE))
                .isTrue();
    }

    /** 아무것도 안 바뀌는 변경은 반영해도 아무 일이 일어나지 않는다. 제안이 될 수 없다. */
    @Test
    void anUpdateThatChangesNothingIsNotAProposal() {
        assertThat(moving(null, null).describesSchedule(ProposalType.UPDATE)).isFalse();
    }

    /** 시각이 아니어도 실제로 얹히는 필드 하나면 변경이 성립한다. "회의 3층으로 옮겼어"가 그렇다. */
    @Test
    void anUpdateThatOnlyMovesTheRoomIsAProposal() {
        ScheduleDraft draft = new ScheduleDraft(
                "회의", null, null, null, null, null, null, "3층 회의실", null, null, null, null, null, null, null);

        assertThat(draft.describesSchedule(ProposalType.UPDATE)).isTrue();
    }

    /** 취소에는 새 시각이 있을 자리가 없다. 대상을 가리킬 이름만 있으면 된다. */
    @Test
    void aCancelNeedsNoNewTime() {
        assertThat(moving(null, null).describesSchedule(ProposalType.CANCEL)).isTrue();
    }

    /** 생성은 그대로다. 만들 일정의 시작을 모르면 만들 수 없다. */
    @Test
    void aCreateStillNeedsAStartAt() {
        assertThat(moving(null, LocalDate.of(2026, 9, 13)).describesSchedule(ProposalType.CREATE))
                .isFalse();
        assertThat(moving(START_AT, null).describesSchedule(ProposalType.CREATE))
                .isTrue();
    }

    /** 생성은 만들 일정의 이름이 있어야 한다. 없으면 무엇을 만들지가 없다. */
    @Test
    void aCreateNeedsATitle() {
        ScheduleDraft draft = new ScheduleDraft(
                "  ", START_AT, null, null, null, null, null, null, null, null, null, null, null, null, null);

        assertThat(draft.describesSchedule(ProposalType.CREATE)).isFalse();
    }

    /**
     * <b>변경·취소는 제목을 요구하지 않는다.</b> 대상을 가리키는 일은 {@code ScheduleReference}가 하고,
     * "내일 일정 전부 미뤄줘"에는 댈 이름이 없다. 이름을 요구하면 그런 요청이 통째로 버려진다 —
     * 실제로 {@code NO_SCHEDULE}로 끝난 입력이 있었다.
     */
    @Test
    void anUnnamedUpdateOrCancelStillCounts() {
        ScheduleDraft moveOnly = new ScheduleDraft(
                null, null, null, 1, null, null, null, null, null, null, null, null, null, null, null);

        assertThat(moveOnly.describesSchedule(ProposalType.UPDATE)).isTrue();
        assertThat(moveOnly.describesSchedule(ProposalType.CANCEL)).isTrue();
    }

    private static ScheduleDraft moving(OffsetDateTime startAt, LocalDate newDate) {
        return new ScheduleDraft(
                "회의", startAt, newDate, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /**
     * 모델은 성격을 낱말("생일")에서 읽고 주기는 규칙에서 세는데, 성격만 맞히고 주기를 빠뜨리는 일이
     * 잦다. 그때는 성격을 믿는다 — 기념일은 해마다 오는 것이라 주기가 곧 성격이다.
     */
    @Test
    void anAnniversaryAlwaysRepeatsYearly() {
        ScheduleDraft draft = kind(DraftCategoryKind.ANNIVERSARY, DraftRecurrence.NONE, null, null);

        assertThat(draft.recurrence()).isEqualTo(DraftRecurrence.YEARLY);
    }

    /** 1=월..7=일. 범위 밖의 수와 겹친 값은 확정 일정까지 가면 회차를 세는 쪽에서 깨진다. */
    @Test
    void keepsOnlyWeekdaysThatExist() {
        ScheduleDraft draft = kind(DraftCategoryKind.PLAIN, DraftRecurrence.WEEKLY, List.of(3, 0, 1, 8, 3, 7), null);

        assertThat(draft.recurrenceWeekdays()).containsExactly(1, 3, 7);
    }

    /** 요일 목록을 받는 주기는 매주뿐이다. 확정 일정이 같은 규칙을 두므로 초안도 같게 둔다. */
    @Test
    void onlyAWeeklyRepeatCarriesWeekdays() {
        ScheduleDraft draft = kind(DraftCategoryKind.PLAIN, DraftRecurrence.MONTHLY, List.of(1, 3), null);

        assertThat(draft.recurrenceWeekdays()).isEmpty();
    }

    /** 처음 있었던 해는 해마다 오는 것에만 있다. */
    @Test
    void onlyAYearlyRepeatCarriesTheFirstYear() {
        ScheduleDraft draft = kind(DraftCategoryKind.PLAIN, DraftRecurrence.WEEKLY, null, 2019);

        assertThat(draft.anniversarySinceYear()).isNull();
    }

    /**
     * 처음 있었던 해는 앞으로 올 수 없다. 모델이 지어냈거나 사용자가 잘못 적은 값인데, 그대로 두면
     * 몇 번째 기념일인지가 음수가 된다.
     */
    @Test
    void dropsAFirstYearThatHasNotHappenedYet() {
        ScheduleDraft draft = kind(DraftCategoryKind.ANNIVERSARY, DraftRecurrence.YEARLY, null, 2030);

        assertThat(draft.anniversarySinceYear()).isNull();
    }

    @Test
    void keepsAFirstYearThatAlreadyHappened() {
        ScheduleDraft draft = kind(DraftCategoryKind.ANNIVERSARY, DraftRecurrence.YEARLY, null, 2019);

        assertThat(draft.anniversarySinceYear()).isEqualTo(2019);
    }

    /** 모델이 다섯 낱말 밖의 무언가를 말해도 해석 전체를 버리지 않는다. 추천이 빗나갈 뿐이다. */
    @Test
    void anUnknownKindReadsAsPlain() {
        assertThat(DraftCategoryKind.of("HABIT")).isEqualTo(DraftCategoryKind.PLAIN);
        assertThat(DraftCategoryKind.of(null)).isEqualTo(DraftCategoryKind.PLAIN);
        assertThat(DraftCategoryKind.of(" challenge ")).isEqualTo(DraftCategoryKind.CHALLENGE);
    }

    private static ScheduleDraft kind(
            DraftCategoryKind kind, DraftRecurrence recurrence, List<Integer> weekdays, Integer sinceYear) {
        return new ScheduleDraft(
                "생일",
                START_AT,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                kind,
                recurrence,
                weekdays,
                null,
                sinceYear);
    }

    private static ScheduleDraft draft(
            DraftRecurrence recurrence, OffsetDateTime endAt, OffsetDateTime recurrenceEndAt) {
        return new ScheduleDraft(
                "워크샵",
                START_AT,
                null,
                null,
                null,
                endAt,
                null,
                null,
                null,
                null,
                null,
                recurrence,
                null,
                recurrenceEndAt,
                null);
    }
}
