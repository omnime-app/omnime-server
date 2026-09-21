package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;

class ScheduleCompletionTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 21);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final Clock clock = Clock.fixed(Instant.parse("2026-09-21T09:00:00Z"), ZoneOffset.UTC);

    private final CompleteScheduleOccurrence complete = new CompleteScheduleOccurrence(schedules, completions, clock);
    private final UncompleteScheduleOccurrence uncomplete = new UncompleteScheduleOccurrence(schedules, completions);
    private final ListScheduleCompletions list = new ListScheduleCompletions(completions);

    @Test
    void writesTheOccurrenceTheAppNamed() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId, "운동");

        complete.complete(userId, schedule.id(), TODAY);

        assertThat(list.forSchedule(schedule.id(), TODAY).recentDates()).containsExactly(TODAY);
    }

    /** 체크는 손가락이 두 번 닿기 쉬운 자리다. 두 번째가 실패로 떨어지면 원하던 상태인데 오류가 뜬다. */
    @Test
    void checkingTwiceIsStillSuccess() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId, "운동");

        complete.complete(userId, schedule.id(), TODAY);
        complete.complete(userId, schedule.id(), TODAY);

        assertThat(list.forSchedule(schedule.id(), TODAY).total()).isEqualTo(1);
    }

    /** 원하던 상태가 이미 되어 있다. */
    @Test
    void uncheckingSomethingThatWasNeverCheckedIsStillSuccess() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId, "운동");

        uncomplete.uncomplete(userId, schedule.id(), TODAY);

        assertThat(list.forSchedule(schedule.id(), TODAY).recentDates()).isEmpty();
    }

    /** 회차마다 따로 적힌다. 일정 행에 칸 하나를 두면 오늘 체크가 모든 회차를 완료로 만든다. */
    @Test
    void keepsEachOccurrenceApart() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId, "운동");

        complete.complete(userId, schedule.id(), TODAY.minusDays(2));
        complete.complete(userId, schedule.id(), TODAY);

        assertThat(list.forSchedule(schedule.id(), TODAY).recentDates()).containsExactly(TODAY.minusDays(2), TODAY);
    }

    @Test
    void refusesToTouchAnotherPersonsSchedule() {
        UUID owner = UUID.randomUUID();
        Schedule schedule = save(owner, "운동");
        UUID intruder = UUID.randomUUID();

        assertThatThrownBy(() -> complete.complete(intruder, schedule.id(), TODAY))
                .isInstanceOf(ScheduleNotFoundException.class);
        assertThatThrownBy(() -> uncomplete.uncomplete(intruder, schedule.id(), TODAY))
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    /** 달력 한 화면이 그리는 구간만 준다. 그 밖의 회차까지 실으면 응답이 이유 없이 커진다. */
    @Test
    void givesOnlyTheRangeTheCalendarDraws() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId, "운동");
        complete.complete(userId, schedule.id(), TODAY.minusDays(40));
        complete.complete(userId, schedule.id(), TODAY);

        var inRange = list.inRange(List.of(schedule.id()), TODAY.minusDays(7), TODAY.plusDays(7));

        assertThat(inRange.get(schedule.id())).containsExactly(TODAY);
    }

    /** 전체 횟수는 최근 구간과 따로 센다. 끝난 챌린지의 성적이 이 값을 쓴다. */
    @Test
    void countsEverythingEvenBeyondTheRecentWindow() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId, "운동");
        complete.complete(userId, schedule.id(), TODAY.minusDays(500));
        complete.complete(userId, schedule.id(), TODAY);

        var log = list.forSchedule(schedule.id(), TODAY);

        assertThat(log.recentDates()).containsExactly(TODAY);
        assertThat(log.total()).isEqualTo(2);
    }

    @Test
    void asksNothingWhenThereAreNoSchedulesToLookUp() {
        assertThat(list.inRange(List.of(), TODAY, TODAY)).isEmpty();
    }

    private Schedule save(UUID userId, String title) {
        OffsetDateTime start = OffsetDateTime.parse("2026-09-21T09:00:00Z");
        return schedules.save(Schedule.create(
                userId,
                new NewSchedule(
                        title,
                        null,
                        start,
                        start.plusHours(1),
                        false,
                        "UTC",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null)));
    }
}
