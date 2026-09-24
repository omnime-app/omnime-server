package com.jaeychoi.omnime.domain.schedule.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 기간 안에 회차가 있는지. 규칙은 앱이 달력을 그리는 것(omnime-ios {@code CalendarEvent.occurs})과 같아야 한다 —
 * 어긋나면 달력에 보이는 회차와 대상 찾기가 보는 회차가 다르다.
 */
class ScheduleOccurrenceTest {

    /** 2026-09-21은 월요일이다. 시각은 서울 기준 오전 10시. */
    private static final OffsetDateTime MONDAY_TEN = OffsetDateTime.parse("2026-09-21T10:00:00+09:00");

    private static final OffsetDateTime WEDNESDAY = OffsetDateTime.parse("2026-09-23T00:00:00+09:00");
    private static final OffsetDateTime THURSDAY = OffsetDateTime.parse("2026-09-24T00:00:00+09:00");

    @Test
    void findsAWeeklySeriesOnlyOnItsWeekday() {
        Schedule mondays = series(ScheduleRecurrence.WEEKLY, List.of(), null, null);

        assertThat(mondays.occursWithin(WEDNESDAY, THURSDAY))
                .as("월요일 회의는 수요일에 회차가 없다")
                .isFalse();
        assertThat(mondays.occursWithin(
                        OffsetDateTime.parse("2026-10-05T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-06T00:00:00+09:00")))
                .isTrue();
    }

    @Test
    void followsTheChosenWeekdays() {
        Schedule mondayAndWednesday = series(ScheduleRecurrence.WEEKLY, List.of(1, 3), null, null);

        assertThat(mondayAndWednesday.occursWithin(WEDNESDAY, THURSDAY)).isTrue();
        assertThat(mondayAndWednesday.occursWithin(THURSDAY, THURSDAY.plusDays(1)))
                .isFalse();
    }

    @Test
    void countsDaysInTheSchedulesOwnTimezone() {
        // 서울 월요일 오전 1시는 UTC로 일요일이다. 회차는 서울의 월요일에 있다.
        Schedule earlyMondays = Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "새벽 운동",
                        null,
                        OffsetDateTime.parse("2026-09-21T01:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-21T02:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        null,
                        null,
                        List.of()));

        assertThat(earlyMondays.occursWithin(
                        OffsetDateTime.parse("2026-09-28T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-29T00:00:00+09:00")))
                .isTrue();
        assertThat(earlyMondays.occursWithin(
                        OffsetDateTime.parse("2026-09-27T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-28T00:00:00+09:00")))
                .as("서울의 일요일에는 없다")
                .isFalse();
    }

    @Test
    void stopsAtTheRecurrenceEnd() {
        Schedule endsNextWeek =
                series(ScheduleRecurrence.DAILY, List.of(), OffsetDateTime.parse("2026-09-22T23:00:00+09:00"), null);

        assertThat(endsNextWeek.occursWithin(WEDNESDAY, THURSDAY)).isFalse();
        assertThat(endsNextWeek.occursWithin(WEDNESDAY.minusDays(1), WEDNESDAY)).isTrue();
    }

    @Test
    void clampsAMonthlySeriesToTheLastDayOfAShortMonth() {
        Schedule onThe31st = Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "월말 정산",
                        null,
                        OffsetDateTime.parse("2026-08-31T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-08-31T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.MONTHLY,
                        null));

        assertThat(onThe31st.occursWithin(
                        OffsetDateTime.parse("2026-09-30T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-01T00:00:00+09:00")))
                .isTrue();
        assertThat(onThe31st.occursWithin(
                        OffsetDateTime.parse("2026-09-29T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-30T00:00:00+09:00")))
                .isFalse();
    }

    @Test
    void findsAYearlySeriesOnItsDayOnly() {
        Schedule birthday = series(ScheduleRecurrence.YEARLY, List.of(), null, null);

        assertThat(birthday.occursWithin(
                        OffsetDateTime.parse("2027-09-21T00:00:00+09:00"),
                        OffsetDateTime.parse("2027-09-22T00:00:00+09:00")))
                .isTrue();
        assertThat(birthday.occursWithin(WEDNESDAY, THURSDAY)).isFalse();
    }

    /** 여러 날에 걸친 회차는 기간보다 앞서 시작해도 기간에 걸린다. */
    @Test
    void catchesAnOccurrenceThatStartedBeforeTheRange() {
        Schedule mondayToWednesday = Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "출장",
                        null,
                        MONDAY_TEN,
                        MONDAY_TEN.plusDays(2),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        null,
                        null,
                        List.of()));

        assertThat(mondayToWednesday.occursWithin(WEDNESDAY, THURSDAY)).isTrue();
        assertThat(mondayToWednesday.occursWithin(THURSDAY, THURSDAY.plusDays(1)))
                .isFalse();
    }

    @Test
    void treatsAOneOffScheduleAsItsOwnOnlyOccurrence() {
        Schedule once = series(ScheduleRecurrence.NONE, List.of(), null, null);

        assertThat(once.occursWithin(MONDAY_TEN.minusHours(1), MONDAY_TEN.plusHours(1)))
                .isTrue();
        assertThat(once.occursWithin(WEDNESDAY, THURSDAY)).isFalse();
    }

    @Test
    void doesNotFindAnythingBeforeTheSeriesStarts() {
        Schedule mondays = series(ScheduleRecurrence.WEEKLY, List.of(), null, null);

        assertThat(mondays.occursWithin(
                        OffsetDateTime.parse("2026-09-14T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-15T00:00:00+09:00")))
                .isFalse();
    }

    /** 2월에 등록한 생일을 9월에 찾으면 보여 줄 회차는 다음 해 2월이다. 기간을 주면 그 안의 첫 회차다. */
    @Test
    void findsTheFirstOccurrenceInARangeOrAfterAMoment() {
        Schedule birthday = Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "엄마 생신",
                        null,
                        OffsetDateTime.parse("2026-02-09T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-02-10T00:00:00+09:00"),
                        true,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.YEARLY,
                        null));
        Schedule mondays = series(ScheduleRecurrence.WEEKLY, List.of(), null, null);

        assertThat(birthday.firstOccurrenceWithin(OffsetDateTime.parse("2026-09-24T12:00:00+09:00"), null))
                .contains(OffsetDateTime.parse("2027-02-09T00:00:00+09:00"));
        assertThat(mondays.firstOccurrenceWithin(
                        OffsetDateTime.parse("2026-10-01T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-08T00:00:00+09:00")))
                .contains(OffsetDateTime.parse("2026-10-05T10:00:00+09:00"));
        assertThat(mondays.firstOccurrenceWithin(WEDNESDAY, THURSDAY)).isEmpty();
        assertThat(birthday.lengthOfOccurrence()).isEqualTo(java.time.Duration.ofDays(1));
    }

    @Test
    void findsNothingAfterTheSeriesEnded() {
        Schedule ended =
                series(ScheduleRecurrence.DAILY, List.of(), OffsetDateTime.parse("2026-09-22T23:00:00+09:00"), null);

        assertThat(ended.firstOccurrenceWithin(OffsetDateTime.parse("2026-09-30T00:00:00+09:00"), null))
                .isEmpty();
    }

    private static Schedule series(
            ScheduleRecurrence recurrence, List<Integer> weekdays, OffsetDateTime recurrenceEndAt, Integer sinceYear) {
        return Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "주간 회의",
                        null,
                        MONDAY_TEN,
                        MONDAY_TEN.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        recurrenceEndAt,
                        null,
                        weekdays,
                        sinceYear,
                        List.of()));
    }
}
