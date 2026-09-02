package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;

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
        ScheduleDraft draft =
                new ScheduleDraft("회의", null, null, null, null, null, null, "3층 회의실", null, null, null, null);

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
        ScheduleDraft draft =
                new ScheduleDraft("  ", START_AT, null, null, null, null, null, null, null, null, null, null);

        assertThat(draft.describesSchedule(ProposalType.CREATE)).isFalse();
    }

    /**
     * <b>변경·취소는 제목을 요구하지 않는다.</b> 대상을 가리키는 일은 {@code ScheduleReference}가 하고,
     * "내일 일정 전부 미뤄줘"에는 댈 이름이 없다. 이름을 요구하면 그런 요청이 통째로 버려진다 —
     * 실제로 {@code NO_SCHEDULE}로 끝난 입력이 있었다.
     */
    @Test
    void anUnnamedUpdateOrCancelStillCounts() {
        ScheduleDraft moveOnly = new ScheduleDraft(null, null, null, 1, null, null, null, null, null, null, null, null);

        assertThat(moveOnly.describesSchedule(ProposalType.UPDATE)).isTrue();
        assertThat(moveOnly.describesSchedule(ProposalType.CANCEL)).isTrue();
    }

    private static ScheduleDraft moving(OffsetDateTime startAt, LocalDate newDate) {
        return new ScheduleDraft("회의", startAt, newDate, null, null, null, null, null, null, null, null, null);
    }

    private static ScheduleDraft draft(
            DraftRecurrence recurrence, OffsetDateTime endAt, OffsetDateTime recurrenceEndAt) {
        return new ScheduleDraft(
                "워크샵", START_AT, null, null, null, endAt, null, null, null, null, recurrence, recurrenceEndAt);
    }
}
