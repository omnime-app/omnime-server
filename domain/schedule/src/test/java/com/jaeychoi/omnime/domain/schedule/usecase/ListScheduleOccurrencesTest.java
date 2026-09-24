package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleRangeTooLargeException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;

/** 기간 안에 실제로 있는 회차. 계열 행을 그대로 주는 기간 조회와 달리 회차마다 한 줄이다. */
class ListScheduleOccurrencesTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ListScheduleOccurrences occurrences = new ListScheduleOccurrences(schedules, overrides);

    /** 월요일에만 도는 회의는 수요일 하루에 없다. 기간 조회(/range)는 이 계열을 준다. */
    @Test
    void leavesOutASeriesWithNoOccurrenceInThePeriod() {
        save("주간 회의", at(2026, 9, 21, 10), at(2026, 9, 21, 11), ScheduleRecurrence.WEEKLY, List.of());

        assertThat(occurrences.list(USER_ID, at(2026, 9, 23, 0), at(2026, 9, 24, 0), SEOUL))
                .isEmpty();
        assertThat(new ListSchedulesInRange(schedules).list(USER_ID, at(2026, 9, 23, 0), at(2026, 9, 24, 0)))
                .as("기간 조회는 계열 행을 그대로 준다")
                .hasSize(1);
    }

    @Test
    void listsEveryOccurrenceInStartOrder() {
        Schedule weekly = save("주간 회의", at(2026, 9, 21, 10), at(2026, 9, 21, 11), ScheduleRecurrence.WEEKLY, List.of());
        Schedule dentist = save("치과", at(2026, 9, 29, 9), at(2026, 9, 29, 10), ScheduleRecurrence.NONE, List.of());

        List<ScheduleOccurrence> found = occurrences.list(USER_ID, at(2026, 9, 28, 0), at(2026, 10, 6, 0), SEOUL);

        assertThat(found)
                .extracting(occurrence -> occurrence.schedule().id(), ScheduleOccurrence::date)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(weekly.id(), LocalDate.of(2026, 9, 28)),
                        org.assertj.core.groups.Tuple.tuple(dentist.id(), LocalDate.of(2026, 9, 29)),
                        org.assertj.core.groups.Tuple.tuple(weekly.id(), LocalDate.of(2026, 10, 5)));
        assertThat(found.getFirst().startAt()).isEqualTo(at(2026, 9, 28, 10));
        assertThat(found.getFirst().endAt()).isEqualTo(at(2026, 9, 28, 11));
    }

    /** 며칠째 기념일의 회차는 첫날에서 한참 뒤라 겹침으로 걸리지 않는다. 따로 읽어 펼친다. */
    @Test
    void includesACountingDayFarFromItsStart() {
        Schedule met = save("우리 만난 날", at(2026, 6, 1, 0), null, ScheduleRecurrence.NONE, List.of(100));

        assertThat(occurrences.list(USER_ID, at(2026, 9, 1, 0), at(2026, 9, 30, 0), SEOUL))
                .extracting(occurrence -> occurrence.schedule().id(), ScheduleOccurrence::date)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(met.id(), LocalDate.of(2026, 9, 9)));
    }

    /** 날은 사용자 시간대가 정한다. 서울 월요일 01시 회의는 뉴욕의 일요일이다. */
    @Test
    void countsDaysInTheUsersZone() {
        save("새벽 회의", at(2026, 9, 21, 1), at(2026, 9, 21, 2), ScheduleRecurrence.WEEKLY, List.of());
        ZoneId newYork = ZoneId.of("America/New_York");
        OffsetDateTime sundayInNewYork =
                ZonedDateTime.of(2026, 9, 27, 0, 0, 0, 0, newYork).toOffsetDateTime();

        assertThat(occurrences.list(USER_ID, sundayInNewYork, sundayInNewYork.plusDays(1), newYork))
                .extracting(ScheduleOccurrence::date)
                .containsExactly(LocalDate.of(2026, 9, 27));
    }

    @Test
    void refusesAnEmptyOrTooLongPeriod() {
        assertThatThrownBy(() -> occurrences.list(USER_ID, at(2026, 9, 1, 0), at(2026, 9, 1, 0), SEOUL))
                .isInstanceOf(InvalidScheduleRangeException.class);
        assertThatThrownBy(() -> occurrences.list(USER_ID, at(2026, 9, 1, 0), at(2026, 12, 3, 0), SEOUL))
                .isInstanceOf(ScheduleRangeTooLargeException.class);
    }

    /** 위젯(77일)과 아이폰 캘린더 동기화 창(92일)이 한 번에 본다. 92일째 끝까지는 받고 그 뒤는 막는다. */
    @Test
    void acceptsNinetyTwoDaysSoTheWidgetAndTheSyncWindowFitInOneCall() {
        OffsetDateTime from = at(2026, 9, 1, 0);

        assertThat(occurrences.list(USER_ID, from, from.plusDays(92), SEOUL)).isEmpty();
        assertThatThrownBy(
                        () -> occurrences.list(USER_ID, from, from.plusDays(92).plusMinutes(1), SEOUL))
                .isInstanceOf(ScheduleRangeTooLargeException.class);
    }

    @Test
    void takesTheLimitFromConfiguration() {
        ListScheduleOccurrences narrow = new ListScheduleOccurrences(schedules, overrides, 7);
        OffsetDateTime from = at(2026, 9, 1, 0);

        assertThatThrownBy(() -> narrow.list(USER_ID, from, from.plusDays(8), SEOUL))
                .isInstanceOf(ScheduleRangeTooLargeException.class);
    }

    private Schedule save(
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            ScheduleRecurrence recurrence,
            List<Integer> milestoneDays) {
        return schedules.save(Schedule.create(
                USER_ID,
                new NewSchedule(
                        title,
                        null,
                        startAt,
                        endAt,
                        endAt == null,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        null,
                        null,
                        List.of(),
                        null,
                        milestoneDays)));
    }

    private static OffsetDateTime at(int year, int month, int day, int hour) {
        return ZonedDateTime.of(year, month, day, hour, 0, 0, 0, SEOUL).toOffsetDateTime();
    }

    /**
     * 회차 예외를 따른다 — 지운 회차는 빠지고, 옮긴 회차는 새 시각에 원래 날짜를 달고 나온다. 끝난 계열의 회차를 끝 뒤로
     * 옮기면(OVR-05) 계열의 칸은 기간 밖인데도 그 회차가 든다.
     */
    @Test
    void followsOccurrenceOverrides() {
        Schedule weekly = save("주간 회의", at(2026, 9, 21, 10), at(2026, 9, 21, 11), ScheduleRecurrence.WEEKLY, List.of());
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28)));
        overrides.given(
                weekly.id(),
                OccurrenceOverride.of(
                        LocalDate.of(2026, 10, 5), at(2026, 10, 7, 14), at(2026, 10, 7, 15), false, "분기 회의", null));

        List<ScheduleOccurrence> found = occurrences.list(USER_ID, at(2026, 9, 28, 0), at(2026, 10, 13, 0), SEOUL);

        assertThat(found)
                .extracting(ScheduleOccurrence::originalDate, ScheduleOccurrence::date, ScheduleOccurrence::title)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(
                                LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 7), "분기 회의"),
                        org.assertj.core.groups.Tuple.tuple(
                                LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 12), "주간 회의"));
    }

    /**
     * 상한은 달력 날이 아니라 고정 길이 92×24시간이다. 뉴욕 서머타임이 끝나는 날(11/1)을 낀 자정~자정 92일치는 2,209시간이라
     * 거절되고, 정확히 2,208시간은 받는다.
     */
    @Test
    void theLimitIsAFixedNinetyTwoTimesTwentyFourHours() {
        OffsetDateTime from = OffsetDateTime.parse("2026-09-15T00:00:00-04:00");
        OffsetDateTime calendarDays = from.atZoneSameInstant(ZoneId.of("America/New_York"))
                .plusDays(92)
                .toOffsetDateTime();

        assertThat(java.time.Duration.between(from, calendarDays).toHours()).isEqualTo(92 * 24 + 1);
        assertThatThrownBy(() -> occurrences.list(USER_ID, from, calendarDays, SEOUL))
                .isInstanceOf(ScheduleRangeTooLargeException.class);
        assertThat(occurrences.list(USER_ID, from, from.plusHours(92 * 24), SEOUL))
                .isEmpty();
    }
}
