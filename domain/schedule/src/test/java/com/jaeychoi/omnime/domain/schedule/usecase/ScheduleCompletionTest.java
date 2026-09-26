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
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;

class ScheduleCompletionTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 21);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final Clock clock = Clock.fixed(Instant.parse("2026-09-21T09:00:00Z"), ZoneOffset.UTC);

    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleStepChecks checks = new InMemoryScheduleStepChecks();
    private final ReplaceScheduleSteps replaceSteps =
            new ReplaceScheduleSteps(schedules, steps, checks, userId -> 10, 40, clock);
    private final ListScheduleSteps listSteps = new ListScheduleSteps(steps, checks);

    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final CompleteScheduleOccurrence complete =
            new CompleteScheduleOccurrence(schedules, completions, steps, checks, overrides, clock);
    private final UncompleteScheduleOccurrence uncomplete =
            new UncompleteScheduleOccurrence(schedules, completions, overrides);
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

    /**
     * <b>위를 끝냈으면 안에 있던 것도 끝난 것이다.</b> 일을 해내 놓고 하위 작업을 하나씩 더 눌러야
     * 하면, 남은 체크는 할 일이 아니라 치워야 할 자국이 된다.
     */
    @Test
    void checkingOffTheTodoChecksOffEveryStep() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId, "제안서 내기");
        replaceSteps.replace(userId, schedule.id(), List.of("자료 모으기", "초안 쓰기", "검토 받기"));

        complete.complete(userId, schedule.id(), TODAY);

        assertThat(listSteps.forSchedule(schedule.id())).allMatch(ScheduleStep::isDone);
    }

    /**
     * <b>되돌릴 때는 따라오지 않는다.</b> 손으로 눌러 둔 체크를 함께 지우면 그때까지 해낸 것이
     * 사라진다 — 잘못 누른 완료 하나로 잃기에는 크다.
     */
    @Test
    void undoingTheTodoLeavesTheStepsChecked() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId, "제안서 내기");
        replaceSteps.replace(userId, schedule.id(), List.of("자료 모으기", "초안 쓰기"));
        complete.complete(userId, schedule.id(), TODAY);

        uncomplete.uncomplete(userId, schedule.id(), TODAY);

        assertThat(listSteps.forSchedule(schedule.id())).allMatch(ScheduleStep::isDone);
    }

    /** 이미 눌러 둔 것의 시각을 덮지 않는다 — 언제 했는지가 사라진다. */
    @Test
    void keepsWhenAnAlreadyCheckedStepWasDone() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId, "제안서 내기");
        List<ScheduleStep> created = replaceSteps.replace(userId, schedule.id(), List.of("자료 모으기", "초안 쓰기"));
        steps.setDone(schedule.id(), created.getFirst().id(), Instant.parse("2026-09-20T01:00:00Z"));

        complete.complete(userId, schedule.id(), TODAY);

        assertThat(listSteps.forSchedule(schedule.id()).getFirst().doneAt().toInstant())
                .isEqualTo(Instant.parse("2026-09-20T01:00:00Z"));
    }

    /** 하위 작업이 없는 일정에서는 아무 일도 없다. 챌린지와 할 일이 여기로 온다. */
    @Test
    void doesNothingExtraForAScheduleWithoutSteps() {
        UUID userId = UUID.randomUUID();
        Schedule schedule = save(userId, "운동");

        complete.complete(userId, schedule.id(), TODAY);

        assertThat(listSteps.forSchedule(schedule.id())).isEmpty();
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

    /**
     * OVR-20. 옛 앱은 옮긴 회차를 옮긴 날짜로 체크한다. 완료 기록의 키는 원래 날짜라 그리로 맞춰 적고, 되돌리기도 같은 키를
     * 지운다. 규칙의 회차인 날은 받은 그대로다.
     */
    @Test
    void writesAMovedOccurrenceUnderItsOriginalDate() {
        UUID userId = UUID.randomUUID();
        java.time.ZoneId seoul = java.time.ZoneId.of("Asia/Seoul");
        Schedule weekly = schedules.given(Schedule.create(
                userId,
                new NewSchedule(
                        "주간 회의",
                        null,
                        OffsetDateTime.parse("2026-09-21T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-21T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence.WEEKLY,
                        null)));
        overrides.given(
                weekly.id(),
                OccurrenceOverride.of(
                        LocalDate.of(2026, 9, 28),
                        OffsetDateTime.parse("2026-09-30T14:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-30T15:00:00+09:00"),
                        false,
                        null,
                        null));

        complete.complete(userId, weekly.id(), LocalDate.of(2026, 9, 30), seoul);
        complete.complete(userId, weekly.id(), LocalDate.of(2026, 10, 5), seoul);

        assertThat(completions.datesSince(weekly.id(), LocalDate.of(2026, 9, 1)))
                .containsExactly(LocalDate.of(2026, 9, 28), LocalDate.of(2026, 10, 5));

        uncomplete.uncomplete(userId, weekly.id(), LocalDate.of(2026, 9, 30), seoul);

        assertThat(completions.datesSince(weekly.id(), LocalDate.of(2026, 9, 1)))
                .containsExactly(LocalDate.of(2026, 10, 5));
    }
}
