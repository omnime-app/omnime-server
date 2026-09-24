package com.jaeychoi.omnime.domain.schedule.occurrence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 회차 규칙. <b>omnime-ios의 같은 시험을 옮겨 왔다</b> — {@code EventRecurrenceTests}, {@code RecurrenceWeekdayTests},
 * {@code AnniversarySinceYearOccurrenceTests}, {@code TimeZoneHandlingTests}(하루의 경계), {@code AnniversaryCountdownTests}
 * (며칠째). 앱과 서버가 같은 날에 같은 회차를 말해야 한다. 이름은 앱 시험의 이름을 따른다.
 */
class ScheduleOccurrencesTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final ZoneId UTC = ZoneId.of("UTC");

    /** EventRecurrenceExpansionTests — 서울 달력, 시작은 오전 9시. */
    @Nested
    class Expansion {

        @Test
        void dailyOccursEveryDay() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.DAILY, at(2026, 3, 1, 9), null);
            for (int offset = 0; offset <= 10; offset++) {
                assertThat(event.occursOn(LocalDate.of(2026, 3, 1).plusDays(offset)))
                        .as(offset + "일 뒤")
                        .isTrue();
            }
        }

        @Test
        void weeklyOccursEverySeventhDay() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.WEEKLY, at(2026, 3, 4, 9), null);
            assertThat(event.occursOn(LocalDate.of(2026, 3, 11))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2026, 3, 18))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2026, 5, 13))).isTrue();
            for (int offset = 1; offset <= 6; offset++) {
                assertThat(event.occursOn(LocalDate.of(2026, 3, 4).plusDays(offset)))
                        .isFalse();
            }
        }

        @Test
        void monthlyOccursOnSameDayOfMonth() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.MONTHLY, at(2026, 3, 15, 9), null);
            assertThat(event.occursOn(LocalDate.of(2026, 4, 15))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2026, 12, 15))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2027, 1, 15))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2026, 4, 14))).isFalse();
        }

        @Test
        void monthlyClampsToShortMonthEnd() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.MONTHLY, at(2026, 1, 31, 9), null);
            assertThat(event.occursOn(LocalDate.of(2026, 2, 28))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2026, 2, 27))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2026, 4, 30))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2026, 4, 29))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2026, 5, 31))).isTrue();
        }

        @Test
        void monthlyClampsInLeapYear() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.MONTHLY, at(2026, 1, 31, 9), null);
            assertThat(event.occursOn(LocalDate.of(2028, 2, 29))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2028, 2, 28))).isFalse();
        }

        @Test
        void yearlyOccursOnSameMonthAndDay() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.YEARLY, at(2026, 5, 20, 9), null);
            assertThat(event.occursOn(LocalDate.of(2027, 5, 20))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2030, 5, 20))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2027, 5, 19))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2027, 6, 20))).isFalse();
        }

        @Test
        void yearlyClampsLeapDay() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.YEARLY, at(2028, 2, 29, 9), null);
            assertThat(event.occursOn(LocalDate.of(2029, 2, 28))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2029, 3, 1))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2032, 2, 29))).isTrue();
        }

        @Test
        void neverOccursBeforeStart() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.DAILY, at(2026, 3, 10, 9), null);
            assertThat(event.occursOn(LocalDate.of(2026, 3, 9))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2025, 3, 10))).isFalse();
        }

        @Test
        void multiDayRecurrenceKeepsItsSpan() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.WEEKLY, at(2026, 3, 2, 9), at(2026, 3, 4, 18));
            for (int offset = 0; offset <= 2; offset++) {
                assertThat(event.occursOn(LocalDate.of(2026, 3, 9).plusDays(offset)))
                        .as(offset + "일차")
                        .isTrue();
            }
            assertThat(event.occursOn(LocalDate.of(2026, 3, 12))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2026, 3, 8))).isFalse();
        }

        @Test
        void nonRepeatingStaysOnStartDay() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.NONE, at(2026, 3, 10, 9), null);
            assertThat(event.occursOn(LocalDate.of(2026, 3, 10))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2026, 3, 11))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2026, 4, 10))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2027, 3, 10))).isFalse();
        }

        @Test
        void nonRepeatingMultiDayIsUnchanged() {
            ScheduleOccurrences event = repeating(ScheduleRecurrence.NONE, at(2026, 3, 2, 9), at(2026, 3, 4, 18));
            for (int offset = 0; offset <= 2; offset++) {
                assertThat(event.occursOn(LocalDate.of(2026, 3, 2).plusDays(offset)))
                        .isTrue();
            }
            assertThat(event.occursOn(LocalDate.of(2026, 3, 5))).isFalse();
        }
    }

    /** EventOccurrenceSpanTests — 회차의 첫날. */
    @Nested
    class Span {

        @Test
        void dailySeriesBreaksPerOccurrence() {
            ScheduleOccurrences event = repeating(
                    ScheduleRecurrence.DAILY,
                    at(2026, 9, 24, 9),
                    at(2026, 9, 24, 9).plusMinutes(30));

            assertThat(event.occurrenceStartOn(LocalDate.of(2026, 9, 26))).contains(LocalDate.of(2026, 9, 26));
        }

        @Test
        void multiDayEventKeepsItsSpan() {
            ScheduleOccurrences event = allDay(at(2026, 9, 24, 0), at(2026, 9, 26, 0), ScheduleRecurrence.NONE, null);

            assertThat(event.occurrenceStartOn(LocalDate.of(2026, 9, 25))).contains(LocalDate.of(2026, 9, 24));
            assertThat(event.occursOn(LocalDate.of(2026, 9, 26)))
                    .as("자정에 끝나면 그 전날까지다")
                    .isFalse();
        }
    }

    /** RecurrenceWeekdayTests — 2026-09-21은 월요일. */
    @Nested
    class Weekdays {

        private final OffsetDateTime monday = at(2026, 9, 21, 0);

        private ScheduleOccurrences weekly(List<Integer> weekdays) {
            return occurrences(new NewSchedule(
                    "운동",
                    null,
                    monday,
                    null,
                    true,
                    "Asia/Seoul",
                    null,
                    null,
                    null,
                    List.of(),
                    ScheduleRecurrence.WEEKLY,
                    null,
                    null,
                    weekdays));
        }

        @Test
        void runsOnEveryChosenWeekday() {
            ScheduleOccurrences event = weekly(List.of(2, 4));

            assertThat(event.occursOn(day(1))).isTrue();
            assertThat(event.occursOn(day(3))).isTrue();
            assertThat(event.occursOn(day(8))).isTrue();
            assertThat(event.occursOn(day(0))).isFalse();
            assertThat(event.occursOn(day(2))).isFalse();
        }

        @Test
        void fallsBackToTheStartingWeekday() {
            ScheduleOccurrences event = weekly(List.of());

            assertThat(event.occursOn(day(0))).isTrue();
            assertThat(event.occursOn(day(7))).isTrue();
            assertThat(event.occursOn(day(1))).isFalse();
        }

        @Test
        void neverRunsBeforeItStarts() {
            assertThat(weekly(List.of(2, 4)).occursOn(day(-4))).isFalse();
        }

        private LocalDate day(int offset) {
            return LocalDate.of(2026, 9, 21).plusDays(offset);
        }
    }

    /** AnniversarySinceYearOccurrenceTests — 2026-02-09에 등록한 생일. */
    @Nested
    class SinceYear {

        private ScheduleOccurrences birthday(Integer sinceYear) {
            return allDay(at(2026, 2, 9, 0), null, ScheduleRecurrence.YEARLY, sinceYear);
        }

        @Test
        void occursBeforeTheRegisteredYear() {
            ScheduleOccurrences event = birthday(1997);

            assertThat(event.occursOn(LocalDate.of(2024, 2, 9))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2025, 2, 9))).isTrue();
            assertThat(event.occursOn(LocalDate.of(1997, 2, 9))).isTrue();
        }

        @Test
        void stopsAtTheFirstYear() {
            assertThat(birthday(1997).occursOn(LocalDate.of(1996, 2, 9))).isFalse();
        }

        @Test
        void stillOccursFromTheRegisteredYearOn() {
            ScheduleOccurrences event = birthday(1997);

            assertThat(event.occursOn(LocalDate.of(2026, 2, 9))).isTrue();
            assertThat(event.occursOn(LocalDate.of(2030, 2, 9))).isTrue();
        }

        @Test
        void opensOnlyTheSameMonthAndDay() {
            ScheduleOccurrences event = birthday(1997);

            assertThat(event.occursOn(LocalDate.of(2024, 2, 8))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2024, 3, 9))).isFalse();
        }

        @Test
        void withoutAFirstYearNothingChanges() {
            ScheduleOccurrences event = birthday(null);

            assertThat(event.occursOn(LocalDate.of(2025, 2, 9))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2026, 2, 9))).isTrue();
        }

        @Test
        void ignoresAFirstYearAfterTheStart() {
            ScheduleOccurrences event = birthday(2030);

            assertThat(event.occursOn(LocalDate.of(2025, 2, 9))).isFalse();
            assertThat(event.occursOn(LocalDate.of(2026, 2, 9))).isTrue();
        }

        @Test
        void onlyYearlyRepeatsUseIt() {
            ScheduleOccurrences weekly = allDay(at(2026, 2, 9, 0), null, ScheduleRecurrence.WEEKLY, 1997);

            assertThat(weekly.occursOn(LocalDate.of(2025, 2, 9))).isFalse();
        }
    }

    /** TimeZoneHandlingTests "하루의 경계" — 날은 보는 사람의 시간대가 정한다. */
    @Nested
    class DayBoundary {

        @Test
        void lateNightEventStaysOnItsOwnDay() {
            Schedule event = timed(at(2026, 9, 5, 23).plusMinutes(30));

            assertThat(ScheduleOccurrences.of(event, SEOUL).occursOn(LocalDate.of(2026, 9, 5)))
                    .isTrue();
            assertThat(ScheduleOccurrences.of(event, SEOUL).occursOn(LocalDate.of(2026, 9, 6)))
                    .isFalse();
        }

        @Test
        void earlyMorningEventStaysOnItsOwnDay() {
            Schedule event = timed(at(2026, 9, 5, 0).plusMinutes(30));

            assertThat(ScheduleOccurrences.of(event, SEOUL).occursOn(LocalDate.of(2026, 9, 5)))
                    .isTrue();
            assertThat(ScheduleOccurrences.of(event, SEOUL).occursOn(LocalDate.of(2026, 9, 4)))
                    .isFalse();
        }

        @Test
        void theSameInstantFallsOnDifferentDaysPerZone() {
            Schedule event = timed(at(2026, 9, 5, 23).plusMinutes(30));

            assertThat(ScheduleOccurrences.of(event, SEOUL).occursOn(LocalDate.of(2026, 9, 5)))
                    .isTrue();
            assertThat(ScheduleOccurrences.of(event, UTC).occursOn(LocalDate.of(2026, 9, 5)))
                    .isTrue();
            assertThat(ScheduleOccurrences.of(event, NEW_YORK).occursOn(LocalDate.of(2026, 9, 5)))
                    .isTrue();
            assertThat(ScheduleOccurrences.of(event, NEW_YORK).occursOn(LocalDate.of(2026, 9, 6)))
                    .isFalse();
        }

        @Test
        void newYorkDeviceKeepsItsOwnDayBoundary() {
            Schedule event =
                    timed(ZonedDateTime.of(2026, 9, 5, 23, 30, 0, 0, NEW_YORK).toOffsetDateTime());

            assertThat(ScheduleOccurrences.of(event, NEW_YORK).occursOn(LocalDate.of(2026, 9, 5)))
                    .isTrue();
            assertThat(ScheduleOccurrences.of(event, NEW_YORK).occursOn(LocalDate.of(2026, 9, 6)))
                    .isFalse();
        }
    }

    /** AnniversaryCountdownTests — 며칠째 기념일은 첫날에서 센 회차마다 그날 있다. */
    @Nested
    class Milestones {

        @Test
        void occursOnTheMilestoneDayOnly() {
            OffsetDateTime met = at(2026, 6, 1, 0);
            ScheduleOccurrences counted = occurrences(new NewSchedule(
                    "우리 만난 날",
                    null,
                    met,
                    null,
                    true,
                    "Asia/Seoul",
                    null,
                    null,
                    null,
                    List.of(),
                    ScheduleRecurrence.NONE,
                    null,
                    null,
                    List.of(),
                    null,
                    List.of(100, 200, 1000)));

            assertThat(counted.occursOn(LocalDate.of(2026, 6, 1).plusDays(100))).isTrue();
            assertThat(counted.occursOn(LocalDate.of(2026, 6, 1).plusDays(99))).isFalse();
            assertThat(counted.within(at(2026, 9, 1, 0), at(2026, 10, 1, 0)))
                    .extracting(ScheduleOccurrence::date)
                    .containsExactly(LocalDate.of(2026, 9, 9));
        }
    }

    /** 기간 안의 회차 목록. 달력이 그리는 것을 회차 단위로 돌려준다. */
    @Nested
    class Within {

        @Test
        void listsEachOccurrenceWithItsOwnWallClockTime() {
            ScheduleOccurrences mondays =
                    repeating(ScheduleRecurrence.WEEKLY, at(2026, 9, 21, 10), at(2026, 9, 21, 11));

            assertThat(mondays.within(at(2026, 9, 28, 0), at(2026, 10, 12, 0)))
                    .extracting(ScheduleOccurrence::startAt, ScheduleOccurrence::endAt, ScheduleOccurrence::date)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(
                                    at(2026, 9, 28, 10), at(2026, 9, 28, 11), LocalDate.of(2026, 9, 28)),
                            org.assertj.core.groups.Tuple.tuple(
                                    at(2026, 10, 5, 10), at(2026, 10, 5, 11), LocalDate.of(2026, 10, 5)));
        }

        @Test
        void includesAnOccurrenceThatStartedBeforeTheRange() {
            ScheduleOccurrences trips = repeating(ScheduleRecurrence.WEEKLY, at(2026, 3, 2, 9), at(2026, 3, 4, 18));

            assertThat(trips.within(at(2026, 3, 10, 0), at(2026, 3, 11, 0)))
                    .extracting(ScheduleOccurrence::date)
                    .containsExactly(LocalDate.of(2026, 3, 9));
        }

        @Test
        void findsTheNextOccurrenceAfterAMoment() {
            ScheduleOccurrences birthday =
                    allDay(at(2026, 2, 9, 0), at(2026, 2, 10, 0), ScheduleRecurrence.YEARLY, null);

            assertThat(birthday.firstWithin(at(2026, 9, 24, 12), null))
                    .map(ScheduleOccurrence::startAt)
                    .contains(at(2027, 2, 9, 0));
        }

        @Test
        void findsNothingAfterTheSeriesEnded() {
            ScheduleOccurrences ended = occurrences(new NewSchedule(
                    "스터디",
                    null,
                    at(2026, 9, 1, 9),
                    at(2026, 9, 1, 10),
                    false,
                    "Asia/Seoul",
                    null,
                    null,
                    null,
                    List.of(),
                    ScheduleRecurrence.DAILY,
                    at(2026, 9, 10, 9)));

            assertThat(ended.firstWithin(at(2026, 9, 20, 0), null)).isEmpty();
            assertThat(ended.within(at(2026, 9, 9, 0), at(2026, 9, 12, 0)))
                    .extracting(ScheduleOccurrence::date)
                    .containsExactly(LocalDate.of(2026, 9, 9), LocalDate.of(2026, 9, 10));
        }
    }

    private static ScheduleOccurrences repeating(
            ScheduleRecurrence recurrence, OffsetDateTime startAt, OffsetDateTime endAt) {
        return occurrences(new NewSchedule(
                "주간 회의",
                null,
                startAt,
                endAt == null ? startAt : endAt,
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                recurrence,
                null));
    }

    private static ScheduleOccurrences allDay(
            OffsetDateTime startAt, OffsetDateTime endAt, ScheduleRecurrence recurrence, Integer sinceYear) {
        return occurrences(new NewSchedule(
                "생일",
                null,
                startAt,
                endAt,
                true,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                recurrence,
                null,
                null,
                List.of(),
                sinceYear,
                List.of()));
    }

    private static Schedule timed(OffsetDateTime startAt) {
        return Schedule.create(
                UUID.randomUUID(),
                new NewSchedule("회의", null, startAt, startAt, false, "Asia/Seoul", null, null, List.of()));
    }

    private static ScheduleOccurrences occurrences(NewSchedule input) {
        return ScheduleOccurrences.of(Schedule.create(UUID.randomUUID(), input), SEOUL);
    }

    /** 서울 벽시계. */
    private static OffsetDateTime at(int year, int month, int day, int hour) {
        return ZonedDateTime.of(year, month, day, hour, 0, 0, 0, SEOUL).toOffsetDateTime();
    }
}
