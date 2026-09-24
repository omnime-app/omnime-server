package com.jaeychoi.omnime.domain.schedule.step;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceNotFoundException;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.CompleteScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 반복 일정의 하위 작업 체크는 회차마다 따로다(결정 Q3). 목록(제목·순서)은 계열이 함께 쓴다. 날짜 없이 온 체크(옛 앱)는
 * "지금 회차" — 오늘을 포함해 그 뒤로 시작하는 첫 회차 — 에 적힌다(결정 Q-C).
 */
class ScheduleStepChecksTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID USER = UUID.randomUUID();
    /** 2026-09-27 일요일 서울 정오. 매주 월요일 회의의 "지금 회차"는 다음 날(9/28)이다. */
    private static final Clock SUNDAY = Clock.fixed(Instant.parse("2026-09-27T03:00:00Z"), SEOUL);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleStepChecks checks = new InMemoryScheduleStepChecks();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final ReplaceScheduleSteps replace =
            new ReplaceScheduleSteps(schedules, steps, checks, userId -> 10, 255, SUNDAY);
    private final SetScheduleStepDone setDone = new SetScheduleStepDone(schedules, steps, checks, overrides, SUNDAY);
    private final ListScheduleSteps list = new ListScheduleSteps(steps, checks);
    private final CompleteScheduleOccurrence complete =
            new CompleteScheduleOccurrence(schedules, completions, steps, checks, overrides, SUNDAY);

    /** 한 회차를 완료하면 그 회차의 단계만 체크된다 — 예전에는 모든 회차의 단계가 체크됐다. */
    @Test
    void completingOneOccurrenceChecksOnlyItsSteps() {
        Schedule weekly = weeklyWithSteps("안건 모으기", "회의록 보내기");

        complete.complete(USER, weekly.id(), LocalDate.of(2026, 9, 28), SEOUL);

        assertThat(doneTitles(weekly, LocalDate.of(2026, 9, 28))).containsExactly("안건 모으기", "회의록 보내기");
        assertThat(doneTitles(weekly, LocalDate.of(2026, 10, 5))).isEmpty();
        assertThat(list.forSchedule(weekly.id())).noneMatch(ScheduleStep::isDone);
    }

    /** Q-C. 날짜 없이 온 체크는 오늘을 포함해 그 뒤로 시작하는 첫 회차에 적힌다 — 일요일에 준비하면 월요일 회차다. */
    @Test
    void aCheckWithoutADateLandsOnTheCurrentOccurrence() {
        Schedule weekly = weeklyWithSteps("안건 모으기");
        UUID stepId = list.forSchedule(weekly.id()).getFirst().id();

        setDone.set(USER, weekly.id(), stepId, true);

        assertThat(doneTitles(weekly, LocalDate.of(2026, 9, 28))).containsExactly("안건 모으기");
    }

    /** 지운 회차는 "지금 회차"가 아니다 — 다음 회차로 넘어간다. */
    @Test
    void theCurrentOccurrenceSkipsACancelledOne() {
        Schedule weekly = weeklyWithSteps("안건 모으기");
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28)));
        UUID stepId = list.forSchedule(weekly.id()).getFirst().id();

        setDone.set(USER, weekly.id(), stepId, true, null, SEOUL);

        assertThat(doneTitles(weekly, LocalDate.of(2026, 10, 5))).containsExactly("안건 모으기");
    }

    @Test
    void checksAndUnchecksTheNamedOccurrence() {
        Schedule weekly = weeklyWithSteps("안건 모으기", "회의록 보내기");
        UUID first = list.forSchedule(weekly.id()).getFirst().id();

        setDone.set(USER, weekly.id(), first, true, LocalDate.of(2026, 10, 5), SEOUL);
        setDone.set(USER, weekly.id(), first, true, LocalDate.of(2026, 10, 12), SEOUL);
        setDone.set(USER, weekly.id(), first, false, LocalDate.of(2026, 10, 12), SEOUL);

        assertThat(doneTitles(weekly, LocalDate.of(2026, 10, 5))).containsExactly("안건 모으기");
        assertThat(doneTitles(weekly, LocalDate.of(2026, 10, 12))).isEmpty();
        assertThat(list.doneOn(Map.of(weekly.id(), Set.of(LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 12)))))
                .isEqualTo(Map.of(weekly.id(), Map.of(LocalDate.of(2026, 10, 5), 1)));
        assertThatThrownBy(() -> setDone.set(USER, weekly.id(), first, true, LocalDate.of(2026, 10, 6), SEOUL))
                .isInstanceOf(OccurrenceNotFoundException.class);
        assertThatThrownBy(() -> setDone.set(USER, weekly.id(), UUID.randomUUID(), true, null, SEOUL))
                .isInstanceOf(ScheduleStepNotFoundException.class);
    }

    /** 목록을 다시 저장해도 같은 제목의 줄은 id를 물려받는다 — 회차마다 둔 체크가 살아남는다. */
    @Test
    void replacingTheListKeepsTheIdsOfLinesWithTheSameTitle() {
        Schedule weekly = weeklyWithSteps("안건 모으기", "회의록 보내기");
        List<ScheduleStep> before = list.forSchedule(weekly.id());

        replace.replace(USER, weekly.id(), List.of("자료 찾기", "회의록 보내기", "안건 모으기"));

        List<ScheduleStep> after = list.forSchedule(weekly.id());
        assertThat(after.get(1).id()).isEqualTo(before.get(1).id());
        assertThat(after.get(2).id()).isEqualTo(before.get(0).id());
        assertThat(after.get(0).id()).isNotIn(before.get(0).id(), before.get(1).id());
    }

    /** 말로 "리허설 완료로"라고 한 반복 일정의 체크는 그 회차에 적힌다. 계열 칸은 비어 있다. */
    @Test
    void entriesOfARecurringScheduleCheckTheNamedOccurrence() {
        Schedule weekly = weeklyWithSteps("안건 모으기", "회의록 보내기");

        replace.replaceEntries(
                USER,
                weekly.id(),
                List.of(
                        new ReplaceScheduleSteps.Entry("안건 모으기", true),
                        new ReplaceScheduleSteps.Entry("회의록 보내기", false)),
                LocalDate.of(2026, 10, 5));

        assertThat(doneTitles(weekly, LocalDate.of(2026, 10, 5))).containsExactly("안건 모으기");
        assertThat(doneTitles(weekly, LocalDate.of(2026, 9, 28))).isEmpty();
        assertThat(list.forSchedule(weekly.id())).noneMatch(ScheduleStep::isDone);
    }

    /** 반복하지 않는 일정은 지금처럼 단계의 칸 하나다. */
    @Test
    void aOneOffScheduleKeepsItsSingleCheck() {
        Schedule once = schedules.given(Schedule.create(USER, input(ScheduleRecurrence.NONE)));
        replace.replace(USER, once.id(), List.of("보내기"));
        UUID stepId = list.forSchedule(once.id()).getFirst().id();

        setDone.set(USER, once.id(), stepId, true, LocalDate.of(2030, 1, 1), SEOUL);

        assertThat(list.forSchedule(once.id())).allMatch(ScheduleStep::isDone);
        assertThat(checks.countFor(once.id())).isZero();
    }

    private List<String> doneTitles(Schedule schedule, LocalDate date) {
        return list.forOccurrence(schedule, date).stream()
                .filter(ScheduleStep::isDone)
                .map(ScheduleStep::title)
                .toList();
    }

    private Schedule weeklyWithSteps(String... titles) {
        Schedule weekly = schedules.given(Schedule.create(USER, input(ScheduleRecurrence.WEEKLY)));
        replace.replace(USER, weekly.id(), List.of(titles));
        return weekly;
    }

    private static NewSchedule input(ScheduleRecurrence recurrence) {
        return new NewSchedule(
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
                recurrence,
                null);
    }
}
