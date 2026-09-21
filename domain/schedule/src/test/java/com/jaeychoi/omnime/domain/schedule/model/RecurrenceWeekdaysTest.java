package com.jaeychoi.omnime.domain.schedule.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidRecurrenceWeekdaysException;

class RecurrenceWeekdaysTest {

    private static final OffsetDateTime START = OffsetDateTime.parse("2026-09-21T09:00:00Z");

    private Schedule weekly(List<Integer> weekdays) {
        return schedule(ScheduleRecurrence.WEEKLY, weekdays);
    }

    private Schedule schedule(ScheduleRecurrence recurrence, List<Integer> weekdays) {
        return Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "운동",
                        null,
                        START,
                        START.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        null,
                        null,
                        weekdays));
    }

    @Test
    void keepsTheWeekdaysItWasGiven() {
        assertThat(weekly(List.of(2, 4)).recurrenceWeekdays()).containsExactly(2, 4);
    }

    @Test
    void sortsAndDropsDuplicates() {
        assertThat(weekly(List.of(4, 2, 4)).recurrenceWeekdays()).containsExactly(2, 4);
    }

    /// 지금까지의 동작이 그것이고, 비어 있는 것이 곧 그 뜻이다. 값을 지어내 채우면 사용자가 고른 적
    /// 없는 요일이 저장된다.
    @Test
    void leavesItEmptyWhenNothingWasChosen() {
        assertThat(weekly(null).recurrenceWeekdays()).isEmpty();
        assertThat(weekly(List.of()).recurrenceWeekdays()).isEmpty();
    }

    /// 매일로 바꿨다가 매주로 되돌린 사람에게 지운 적 없는 옛 요일이 되살아나면 안 된다.
    @Test
    void clearsTheWeekdaysWhenItIsNotWeekly() {
        assertThat(schedule(ScheduleRecurrence.DAILY, List.of(2, 4)).recurrenceWeekdays())
                .isEmpty();
        assertThat(schedule(ScheduleRecurrence.NONE, List.of(2, 4)).recurrenceWeekdays())
                .isEmpty();
    }

    @Test
    void refusesADayThatIsNotAWeekday() {
        assertThatThrownBy(() -> weekly(List.of(0))).isInstanceOf(InvalidRecurrenceWeekdaysException.class);
        assertThatThrownBy(() -> weekly(List.of(8))).isInstanceOf(InvalidRecurrenceWeekdaysException.class);
    }

    @Test
    void changesTheWeekdaysWithAnUpdate() {
        Schedule original = weekly(List.of(2, 4));

        Schedule updated = original.applying(new ScheduleUpdate(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                ScheduleRecurrence.WEEKLY,
                List.of(1, 3, 5),
                null,
                false,
                null,
                false));

        assertThat(updated.recurrenceWeekdays()).containsExactly(1, 3, 5);
    }

    /// null은 "그대로 두기"다. 요일을 말하지 않는 옛 앱의 수정이 골라 둔 요일을 지우면 안 된다.
    @Test
    void leavesTheWeekdaysAloneWhenTheUpdateDoesNotMentionThem() {
        Schedule original = weekly(List.of(2, 4));

        Schedule updated = original.applying(new ScheduleUpdate(
                "헬스", null, null, null, null, null, null, null, null, false, null, null, null, null, false, null,
                false));

        assertThat(updated.recurrenceWeekdays()).containsExactly(2, 4);
        assertThat(updated.title()).isEqualTo("헬스");
    }
}
