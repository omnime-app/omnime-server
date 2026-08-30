package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;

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

    private static ScheduleDraft draft(
            DraftRecurrence recurrence, OffsetDateTime endAt, OffsetDateTime recurrenceEndAt) {
        return new ScheduleDraft("워크샵", START_AT, endAt, false, null, null, null, recurrence, recurrenceEndAt);
    }
}
