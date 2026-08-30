package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleRangeTooLargeException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 월간 캘린더 그리드용 기간 조회. 겹침 판정({@code startAt < to AND COALESCE(endAt, startAt) > from})이
 * 이 유스케이스에서 가장 틀리기 쉬운 지점이라 경계 케이스를 모두 고정한다.
 */
class ListSchedulesInRangeTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime FROM = OffsetDateTime.parse("2026-04-01T00:00:00Z");
    private static final OffsetDateTime TO = OffsetDateTime.parse("2026-05-01T00:00:00Z");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final ListSchedulesInRange listSchedulesInRange = new ListSchedulesInRange(schedules);

    @Test
    void includesAScheduleEntirelyInsideTheRange() {
        Schedule schedule = save(FROM.plusDays(1), FROM.plusDays(2));

        assertThat(idsInRange()).containsExactly(schedule.id());
    }

    @Test
    void includesAScheduleThatStartsBeforeTheRangeAndEndsInsideIt() {
        Schedule schedule = save(FROM.minusDays(5), FROM.plusDays(1));

        assertThat(idsInRange()).containsExactly(schedule.id());
    }

    @Test
    void includesAScheduleThatStartsInsideTheRangeAndEndsAfterIt() {
        Schedule schedule = save(TO.minusDays(1), TO.plusDays(5));

        assertThat(idsInRange()).containsExactly(schedule.id());
    }

    @Test
    void includesAScheduleThatWrapsTheEntireRange() {
        Schedule schedule = save(FROM.minusDays(30), TO.plusDays(30));

        assertThat(idsInRange()).containsExactly(schedule.id());
    }

    @Test
    void excludesAScheduleEntirelyBeforeTheRange() {
        save(FROM.minusDays(10), FROM.minusDays(5));

        assertThat(idsInRange()).isEmpty();
    }

    @Test
    void excludesAScheduleEntirelyAfterTheRange() {
        save(TO.plusDays(5), TO.plusDays(10));

        assertThat(idsInRange()).isEmpty();
    }

    @Test
    void excludesAScheduleThatEndsExactlyAtFrom() {
        save(FROM.minusDays(1), FROM);

        assertThat(idsInRange()).isEmpty();
    }

    @Test
    void excludesAScheduleThatStartsExactlyAtTo() {
        save(TO, TO.plusDays(1));

        assertThat(idsInRange()).isEmpty();
    }

    @Test
    void aScheduleWithoutEndAtIsJudgedByStartAtAlone() {
        Schedule inside = save(FROM.plusDays(1), null);
        save(TO.plusDays(1), null);

        assertThat(idsInRange()).containsExactly(inside.id());
    }

    @Test
    void includesADailySeriesThatStartedLongBeforeTheRange() {
        Schedule series = saveRecurring(FROM.minusDays(30), ScheduleRecurrence.DAILY, null);

        assertThat(idsInRange()).as("지난달에 만든 매일 반복은 이번 주 조회에도 나와야 한다").containsExactly(series.id());
    }

    @Test
    void excludesASeriesThatAlreadyEndedBeforeTheRange() {
        saveRecurring(FROM.minusDays(30), ScheduleRecurrence.DAILY, FROM.minusDays(1));

        assertThat(idsInRange()).isEmpty();
    }

    @Test
    void includesASeriesThatEndsInsideTheRange() {
        Schedule series = saveRecurring(FROM.minusDays(30), ScheduleRecurrence.WEEKLY, FROM.plusDays(3));

        assertThat(idsInRange()).containsExactly(series.id());
    }

    @Test
    void excludesASeriesThatStartsExactlyAtTo() {
        saveRecurring(TO, ScheduleRecurrence.DAILY, null);

        assertThat(idsInRange()).as("기간은 [from, to)라 to에 시작하는 계열은 다음 기간의 것이다").isEmpty();
    }

    @Test
    void excludesASeriesThatStartsAfterTheRange() {
        saveRecurring(TO.plusDays(1), ScheduleRecurrence.DAILY, null);

        assertThat(idsInRange()).isEmpty();
    }

    @Test
    void anotherUsersScheduleIsExcluded() {
        NewSchedule newSchedule = allDayAt(FROM.plusDays(1));
        schedules.save(Schedule.create(UUID.randomUUID(), newSchedule));

        assertThat(idsInRange()).isEmpty();
    }

    @Test
    void resultsAreSortedByStartAtThenId() {
        Schedule third = save(FROM.plusDays(3), FROM.plusDays(4));
        Schedule first = save(FROM.plusDays(1), FROM.plusDays(2));
        Schedule secondA = save(FROM.plusDays(2), FROM.plusDays(2).plusHours(1));
        Schedule secondB = save(FROM.plusDays(2), FROM.plusDays(2).plusHours(1));
        List<UUID> expectedTieOrder =
                List.of(secondA.id(), secondB.id()).stream().sorted().toList();

        List<UUID> result = idsInRange();

        assertThat(result).hasSize(4);
        assertThat(result.get(0)).isEqualTo(first.id());
        assertThat(result.subList(1, 3)).containsExactlyElementsOf(expectedTieOrder);
        assertThat(result.get(3)).isEqualTo(third.id());
    }

    @Test
    void toNotAfterFromIsRejected() {
        assertThatThrownBy(() -> listSchedulesInRange.list(USER_ID, TO, FROM))
                .isInstanceOf(InvalidScheduleRangeException.class);
        assertThatThrownBy(() -> listSchedulesInRange.list(USER_ID, FROM, FROM))
                .isInstanceOf(InvalidScheduleRangeException.class);
    }

    @Test
    void rangeAtExactlyTheMaximumIsAllowed() {
        OffsetDateTime to = FROM.plusDays(ListSchedulesInRange.MAX_RANGE_DAYS);

        List<Schedule> result = listSchedulesInRange.list(USER_ID, FROM, to);

        assertThat(result).isEmpty();
    }

    @Test
    void rangeBeyondTheMaximumIsRejected() {
        OffsetDateTime to = FROM.plusDays(ListSchedulesInRange.MAX_RANGE_DAYS).plusSeconds(1);

        assertThatThrownBy(() -> listSchedulesInRange.list(USER_ID, FROM, to))
                .isInstanceOf(ScheduleRangeTooLargeException.class);
    }

    private Schedule save(OffsetDateTime startAt, OffsetDateTime endAt) {
        boolean allDay = endAt == null;
        return schedules.save(Schedule.create(
                USER_ID, new NewSchedule("title", null, startAt, endAt, allDay, "UTC", null, null, List.of())));
    }

    private Schedule saveRecurring(
            OffsetDateTime startAt, ScheduleRecurrence recurrence, OffsetDateTime recurrenceEndAt) {
        return schedules.save(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "title",
                        null,
                        startAt,
                        startAt.plusHours(1),
                        false,
                        "UTC",
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        recurrenceEndAt)));
    }

    private static NewSchedule allDayAt(OffsetDateTime startAt) {
        return new NewSchedule("title", null, startAt, null, true, "UTC", null, null, List.of());
    }

    private List<UUID> idsInRange() {
        return listSchedulesInRange.list(USER_ID, FROM, TO).stream()
                .map(Schedule::id)
                .toList();
    }
}
