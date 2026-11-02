package com.jaeychoi.omnime.domain.schedule.lunar;

import static com.jaeychoi.omnime.domain.schedule.lunar.LunarSchedules.SEOUL;
import static com.jaeychoi.omnime.domain.schedule.lunar.LunarSchedules.korean;
import static com.jaeychoi.omnime.domain.schedule.lunar.LunarSchedules.lunar;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;

/**
 * 음력 일정의 검사(서버는 앱을 믿지 않는다)와 회차 엔진의 음력 갈래. 날짜 짝은 자료 파일과 사례표에서 온 것이다(2026-10-30 = 음력 9월 20일,
 * 2025-08-03 = 음력 윤6월 10일, 2026-03-18 = 음력 1월 30일).
 */
class LunarScheduleRulesTest {

    private static final LocalDate NINE_TWENTY_2026 = LocalDate.of(2026, 10, 30);

    @Test
    void createKeepsTheLunarDateWhenTheStartIsThatDay() {
        Schedule schedule = lunar(NINE_TWENTY_2026, korean(9, 20, false), ScheduleRecurrence.YEARLY);

        assertThat(schedule.lunar()).isEqualTo(korean(9, 20, false));
        assertThat(schedule.isLunar()).isTrue();
    }

    @Test
    void createRejectsAStartThatIsAnotherLunarDay() {
        assertThatThrownBy(() -> lunar(NINE_TWENTY_2026.plusDays(1), korean(9, 20, false), ScheduleRecurrence.YEARLY))
                .isInstanceOf(LunarDateMismatchException.class);
        // 같은 달·날이어도 윤달 여부가 다르면 다른 날이다.
        assertThatThrownBy(() -> lunar(LocalDate.of(2025, 8, 3), korean(6, 10, false), ScheduleRecurrence.YEARLY))
                .isInstanceOf(LunarDateMismatchException.class);
    }

    /**
     * 시작 날은 그 반복의 회차 자리면 된다 — 윤6월로 고른 매년 기일이 윤6월이 없는 해(2026)의 6월 20일에서 시작하고, 30일로 고른 매년 일정이 9월이
     * 29일까지인 해(2026)의 29일에서 시작한다. 한 번뿐인 일정은 정확히 그 음력 날이어야 한다. AI가 "오늘부터 처음 오는 그 날"로 고른 시작이 이렇다.
     */
    @Test
    void createAcceptsAStartWhereTheYearlyRuleMovedTheDay() {
        LocalDate sixTwenty2026 = LocalDate.of(2026, 8, 2);
        LocalDate nineTwentyNine2026 = LocalDate.of(2026, 11, 8);

        assertThat(lunar(sixTwenty2026, korean(6, 20, true), ScheduleRecurrence.YEARLY)
                        .lunar())
                .isEqualTo(korean(6, 20, true));
        assertThat(lunar(nineTwentyNine2026, korean(9, 30, false), ScheduleRecurrence.YEARLY)
                        .lunar())
                .isEqualTo(korean(9, 30, false));
        assertThatThrownBy(() -> lunar(sixTwenty2026, korean(6, 20, true), ScheduleRecurrence.NONE))
                .isInstanceOf(LunarDateMismatchException.class);
        assertThatThrownBy(() -> lunar(nineTwentyNine2026, korean(9, 30, false), ScheduleRecurrence.NONE))
                .isInstanceOf(LunarDateMismatchException.class);
        // 윤달이 있는 해(2025)에 윤달로 고른 매년 일정은 평달에서 시작하지 못한다.
        assertThatThrownBy(() -> lunar(LocalDate.of(2025, 7, 14), korean(6, 20, true), ScheduleRecurrence.YEARLY))
                .isInstanceOf(LunarDateMismatchException.class);
    }

    @Test
    void theNextDateFollowsTheYearlyRule() {
        LocalDate today = LocalDate.of(2026, 11, 2);

        assertThat(korean(9, 20, false).nextOnOrAfter(today)).contains(LocalDate.of(2027, 10, 19));
        assertThat(korean(9, 30, false).nextOnOrAfter(today)).contains(LocalDate.of(2026, 11, 8));
        assertThat(korean(6, 20, true).nextOnOrAfter(today)).contains(LocalDate.of(2027, 7, 23));
        assertThat(korean(6, 20, true).nextOnOrAfter(LocalDate.of(2025, 1, 1))).contains(LocalDate.of(2025, 8, 13));
        assertThat(korean(12, 1, false).nextOnOrAfter(LocalDate.of(2049, 12, 30)))
                .isEmpty();
        assertThat(ScheduleLunar.nextDayOnOrAfter(LunarCalendarKind.KOREAN, 1, today))
                .contains(korean(10, 1, false));
    }

    @Test
    void fittingKeepsTheSaidDateForYearlyAndTheExactDateOtherwise() {
        LocalDate sixTwenty2027 = LocalDate.of(2027, 7, 23);

        assertThat(korean(6, 20, true).fittedTo(sixTwenty2027, ScheduleRecurrence.YEARLY))
                .isEqualTo(korean(6, 20, true));
        assertThat(korean(6, 20, true).fittedTo(sixTwenty2027, ScheduleRecurrence.NONE))
                .isEqualTo(korean(6, 20, false));
        assertThat(korean(6, 20, true).fittedTo(sixTwenty2027, ScheduleRecurrence.MONTHLY))
                .isEqualTo(korean(6, 20, false));
        // 날이 옮겨졌으면 새 날을 따른다.
        assertThat(korean(9, 20, false).fittedTo(LocalDate.of(2027, 10, 20), ScheduleRecurrence.YEARLY))
                .isEqualTo(korean(9, 21, false));
    }

    @Test
    void createRejectsAStartOutsideTheData() {
        assertThatThrownBy(() -> lunar(LocalDate.of(2050, 3, 1), korean(1, 1, false), ScheduleRecurrence.NONE))
                .isInstanceOf(LunarOutOfRangeException.class)
                .satisfies(e -> {
                    LunarOutOfRangeException outside = (LunarOutOfRangeException) e;
                    assertThat(outside.firstYear()).isEqualTo(1900);
                    assertThat(outside.lastYear()).isEqualTo(2049);
                });
    }

    @Test
    void lunarDateIsReadInTheSchedulesZoneNotUtc() {
        // 서울 0시 15분은 UTC로 전날이다 — 음력 날은 일정 시간대(서울)의 날로 본다.
        OffsetDateTime startAt = NINE_TWENTY_2026.atTime(0, 15).atZone(SEOUL).toOffsetDateTime();

        assertThat(korean(9, 20, false)
                        .requireOn(startAt.atZoneSameInstant(SEOUL).toLocalDate()))
                .isEqualTo(korean(9, 20, false));
        assertThatThrownBy(() -> korean(9, 20, false)
                        .requireOn(startAt.atZoneSameInstant(ZoneId.of("UTC")).toLocalDate()))
                .isInstanceOf(LunarDateMismatchException.class);
    }

    @Test
    void updateWithClearMakesItSolar() {
        Schedule schedule = lunar(NINE_TWENTY_2026, korean(9, 20, false), ScheduleRecurrence.YEARLY);

        Schedule solar = schedule.applying(update(null, LunarEdit.CLEAR));

        assertThat(solar.lunar()).isNull();
    }

    @Test
    void updateWithANewLunarDateMustMatchTheNewStart() {
        Schedule schedule = lunar(NINE_TWENTY_2026, korean(9, 20, false), ScheduleRecurrence.YEARLY);
        OffsetDateTime newStart = schedule.startAt().plusDays(1);

        Schedule moved = schedule.applying(update(newStart, LunarEdit.set(korean(9, 21, false))));

        assertThat(moved.lunar()).isEqualTo(korean(9, 21, false));
        assertThatThrownBy(() -> schedule.applying(update(newStart, LunarEdit.set(korean(9, 20, false)))))
                .isInstanceOf(LunarDateMismatchException.class);
    }

    @Test
    void updateThatKeepsLunarFollowsTheMovedStart() {
        Schedule schedule = lunar(NINE_TWENTY_2026, korean(9, 20, false), ScheduleRecurrence.YEARLY);

        Schedule sameDay = schedule.applying(update(schedule.startAt().plusHours(3), LunarEdit.KEEP));
        Schedule nextDay = schedule.applying(update(schedule.startAt().plusDays(1), LunarEdit.KEEP));

        assertThat(sameDay.lunar()).isEqualTo(korean(9, 20, false));
        assertThat(nextDay.lunar()).isEqualTo(korean(9, 21, false));
    }

    @Test
    void yearlyFollowsTheLunarDateAcrossYears() {
        Schedule schedule = lunar(NINE_TWENTY_2026, korean(9, 20, false), ScheduleRecurrence.YEARLY);
        ScheduleOccurrences occurrences = ScheduleOccurrences.of(schedule, SEOUL);

        assertThat(occurrences.occursOn(LocalDate.of(2027, 10, 19))).isTrue();
        // 양력 같은 날(10월 30일)에는 돌지 않는다.
        assertThat(occurrences.occursOn(LocalDate.of(2027, 10, 30))).isFalse();
        Optional<ScheduleOccurrence> next = occurrences.firstWithin(
                LocalDate.of(2026, 11, 1).atStartOfDay(SEOUL).toOffsetDateTime(), null);
        assertThat(next).hasValueSatisfying(occurrence -> {
            assertThat(occurrence.date()).isEqualTo(LocalDate.of(2027, 10, 19));
            assertThat(occurrence.startAt().atZoneSameInstant(SEOUL).toLocalTime())
                    .isEqualTo(schedule.startAt().atZoneSameInstant(SEOUL).toLocalTime());
            assertThat(occurrence.endAt()).isEqualTo(occurrence.startAt().plusHours(1));
        });
    }

    @Test
    void yearsOutsideTheDataHaveNoOccurrence() {
        Schedule schedule = lunar(LocalDate.of(2047, 3, 28), korean(3, 3, false), ScheduleRecurrence.YEARLY);

        List<ScheduleOccurrence> after = ScheduleOccurrences.of(schedule, SEOUL)
                .within(LocalDate.of(2049, 4, 5).atStartOfDay(SEOUL).toOffsetDateTime(), null);

        assertThat(after).isEmpty();
    }

    @Test
    void dailyAndWeeklyStaySolarEvenWithALunarDate() {
        Schedule daily = lunar(NINE_TWENTY_2026, korean(9, 20, false), ScheduleRecurrence.DAILY);
        Schedule weekly = lunar(NINE_TWENTY_2026, korean(9, 20, false), ScheduleRecurrence.WEEKLY);

        assertThat(ScheduleOccurrences.of(daily, SEOUL).occursOn(NINE_TWENTY_2026.plusDays(1)))
                .isTrue();
        assertThat(ScheduleOccurrences.of(weekly, SEOUL).occursOn(NINE_TWENTY_2026.plusDays(7)))
                .isTrue();
        assertThat(ScheduleOccurrences.of(weekly, SEOUL).occursOn(NINE_TWENTY_2026.plusDays(1)))
                .isFalse();
    }

    @Test
    void sinceYearStartsTheLunarAnniversaryInThatLunarYear() {
        Schedule schedule = lunar(NINE_TWENTY_2026, korean(9, 20, false), ScheduleRecurrence.YEARLY, true, 2024);
        ScheduleOccurrences occurrences = ScheduleOccurrences.of(schedule, SEOUL);
        LocalDate in2024 = korean(9, 20, false).yearlyIn(2024).orElseThrow();
        LocalDate in2023 = korean(9, 20, false).yearlyIn(2023).orElseThrow();

        assertThat(occurrences.occursOn(in2024)).isTrue();
        assertThat(occurrences.occursOn(in2023)).isFalse();
        assertThat(occurrences.firstKey()).contains(in2024);
    }

    @Test
    void cancelledLunarOccurrenceIsSkipped() {
        Schedule schedule = lunar(NINE_TWENTY_2026, korean(9, 20, false), ScheduleRecurrence.YEARLY);
        LocalDate next = LocalDate.of(2027, 10, 19);
        ScheduleOccurrences occurrences = ScheduleOccurrences.of(
                schedule, SEOUL, OccurrenceOverrides.of(List.of(OccurrenceOverride.cancelled(next))));

        assertThat(occurrences.startsOn(next)).isTrue();
        assertThat(occurrences.occursOn(next)).isFalse();
    }

    @Test
    void viewerInAnotherZoneSeesTheSameInstants() {
        Schedule schedule = lunar(NINE_TWENTY_2026, korean(9, 20, false), ScheduleRecurrence.YEARLY);
        ZoneId losAngeles = ZoneId.of("America/Los_Angeles");
        OffsetDateTime from = LocalDate.of(2026, 1, 1).atStartOfDay(SEOUL).toOffsetDateTime();
        OffsetDateTime to = LocalDate.of(2029, 1, 1).atStartOfDay(SEOUL).toOffsetDateTime();

        List<java.time.Instant> seoul = instants(ScheduleOccurrences.of(schedule, SEOUL), from, to);
        List<java.time.Instant> abroad = instants(ScheduleOccurrences.of(schedule, losAngeles), from, to);

        assertThat(abroad).hasSize(3).containsExactlyElementsOf(seoul);
    }

    @Test
    void splitMonthlySeriesCarriesTheDayIntoTheNewMonth() {
        ScheduleLunar thirtieth = korean(1, 30, false);
        LocalDate shortMonthDay = LocalDate.of(2026, 4, 16);

        assertThat(thirtieth.continuingFrom(shortMonthDay, ScheduleRecurrence.MONTHLY))
                .satisfies(next -> {
                    assertThat(next.day()).isEqualTo(30);
                    assertThat(next.landsOn(shortMonthDay, ScheduleRecurrence.MONTHLY))
                            .isTrue();
                });
        assertThat(thirtieth.continuingFrom(shortMonthDay, ScheduleRecurrence.YEARLY))
                .isEqualTo(thirtieth);
    }

    private static List<java.time.Instant> instants(
            ScheduleOccurrences occurrences, OffsetDateTime from, OffsetDateTime to) {
        List<java.time.Instant> found = new java.util.ArrayList<>();
        for (OffsetDateTime cursor = from; cursor.isBefore(to); cursor = cursor.plusYears(1)) {
            OffsetDateTime start = cursor;
            occurrences.within(cursor, cursor.plusYears(1)).stream()
                    .filter(occurrence -> !occurrence.startAt().isBefore(start))
                    .forEach(occurrence -> found.add(occurrence.startAt().toInstant()));
        }
        return found;
    }

    private static ScheduleUpdate update(OffsetDateTime startAt, LunarEdit lunar) {
        return new ScheduleUpdate(
                null,
                null,
                startAt,
                startAt == null ? null : startAt.plusHours(1),
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                false,
                null,
                lunar);
    }
}
