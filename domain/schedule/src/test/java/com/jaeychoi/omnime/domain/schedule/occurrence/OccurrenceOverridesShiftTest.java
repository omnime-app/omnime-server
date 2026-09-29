package com.jaeychoi.omnime.domain.schedule.occurrence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;

/**
 * 계열을 <b>날짜째 옮기면</b> 회차 예외도 같은 날 수만큼 따라간다(2026-09-29 결정 9, {@link OccurrenceOverrides#seriesDayShift}). 계열은
 * 9/21(월) 10~11시 매주이고, 예외는 9/28 회차를 9/29 14~16시로 옮긴 것이다.
 */
class OccurrenceOverridesShiftTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 28);
    private static final OccurrenceOverride MOVED = OccurrenceOverride.of(
            MONDAY,
            OffsetDateTime.parse("2026-09-29T14:00+09:00"),
            OffsetDateTime.parse("2026-09-29T16:00+09:00"),
            false,
            null,
            null);
    private static final OccurrenceOverrides EXISTING = OccurrenceOverrides.of(List.of(MOVED));

    @Test
    void aTwoDayShiftOfAWeeklySeriesMovesTheKeyAndTheMovedTime() {
        Schedule weekly = series(ScheduleRecurrence.WEEKLY, List.of());
        Schedule after = weekly.applying(moved("2026-09-23T10:00+09:00", null));

        OccurrenceOverrides kept = EXISTING.reconciled(weekly, after, SEOUL);

        assertThat(kept.all()).hasSize(1);
        assertThat(kept.all().getFirst().date()).isEqualTo(MONDAY.plusDays(2));
        assertThat(kept.all().getFirst().startAt()).isEqualTo(OffsetDateTime.parse("2026-10-01T14:00+09:00"));
        assertThat(EXISTING.droppedBy(weekly, after, SEOUL)).isZero();
    }

    @Test
    void anExplicitWeekdayListMustMoveTooForTheOverridesToFollow() {
        Schedule weekly = series(ScheduleRecurrence.WEEKLY, List.of(1));

        Schedule shifted = weekly.applying(moved("2026-09-23T10:00+09:00", List.of(3)));
        Schedule startOnly = weekly.applying(moved("2026-09-23T10:00+09:00", null));

        assertThat(EXISTING.reconciled(weekly, shifted, SEOUL).all())
                .extracting(OccurrenceOverride::date)
                .containsExactly(MONDAY.plusDays(2));
        // 시작만 옮기고 요일은 그대로인 수정은 요일을 바꾼 것이 아니다 — 월요일 키는 여전히 회차라 제자리에 남는다.
        assertThat(EXISTING.reconciled(weekly, startOnly, SEOUL).all())
                .extracting(OccurrenceOverride::date)
                .containsExactly(MONDAY);
    }

    @Test
    void aWeekLongShiftLeavesOverridesInPlace() {
        Schedule weekly = series(ScheduleRecurrence.WEEKLY, List.of());
        Schedule after = weekly.applying(moved("2026-09-28T10:00+09:00", null));

        assertThat(EXISTING.reconciled(weekly, after, SEOUL).all())
                .extracting(OccurrenceOverride::date)
                .containsExactly(MONDAY);
    }

    @Test
    void weekdaysShiftWrapAroundTheWeekAndStaySorted() {
        Schedule weekly = series(ScheduleRecurrence.WEEKLY, List.of(1, 3, 6));

        assertThat(weekly.weekdaysShiftedBy(2)).containsExactly(1, 3, 5);
        assertThat(weekly.weekdaysShiftedBy(-1)).containsExactly(2, 5, 7);
    }

    private static Schedule series(ScheduleRecurrence recurrence, List<Integer> weekdays) {
        return Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "주간 회의",
                        null,
                        OffsetDateTime.parse("2026-09-21T10:00+09:00"),
                        OffsetDateTime.parse("2026-09-21T11:00+09:00"),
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

    private static ScheduleUpdate moved(String startAt, List<Integer> weekdays) {
        OffsetDateTime start = OffsetDateTime.parse(startAt);
        return new ScheduleUpdate(
                null,
                null,
                start,
                start.plusHours(1),
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                weekdays,
                null,
                false,
                null,
                false);
    }
}
