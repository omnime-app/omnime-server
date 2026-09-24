package com.jaeychoi.omnime.domain.schedule.step;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

import lombok.RequiredArgsConstructor;

/**
 * 화면이 읽을 단계를 꺼낸다.
 *
 * <p><b>목록에는 단계를 싣지 않는다.</b> 달력 칸에 뜨는 것은 "2/5" 두 숫자뿐이고, 서른 건×다섯 줄이면
 * 아무도 열어 보지 않을 값을 위해 응답이 커진다. 제목은 상세에서만 준다.
 *
 * <p>반복 일정은 목록을 계열이 함께 쓰고 체크는 회차마다다({@link ScheduleStepChecks}) — 회차를 말해 읽는다.
 */
@RequiredArgsConstructor
public class ListScheduleSteps {

    private final ScheduleSteps steps;
    private final ScheduleStepChecks checks;

    public List<ScheduleStep> forSchedule(UUID scheduleId) {
        return steps.of(scheduleId);
    }

    /** 반복 계열이면 그 회차(원래 날짜)의 체크로 그린 목록, 반복이 아니면 단계 그대로다. */
    public List<ScheduleStep> forOccurrence(Schedule schedule, LocalDate occurrenceDate) {
        List<ScheduleStep> list = steps.of(schedule.id());
        if (schedule.recurrence() == ScheduleRecurrence.NONE || list.isEmpty()) {
            return list;
        }
        Map<UUID, OffsetDateTime> checked = checks.on(schedule.id(), occurrenceDate);
        return list.stream()
                .map(step -> new ScheduleStep(step.id(), step.title(), step.sortOrder(), checked.get(step.id())))
                .toList();
    }

    /** 단계 수와, 반복이 아닌 일정의 해낸 수. 반복 계열의 해낸 수는 {@link #doneOn}으로 회차마다 센다. */
    public Map<UUID, ScheduleStepProgress> progress(Collection<UUID> scheduleIds) {
        return scheduleIds.isEmpty() ? Map.of() : steps.progressOf(scheduleIds);
    }

    /** 반복 계열의 회차(원래 날짜)마다 해낸 수. 키가 없으면 0이다. */
    public Map<UUID, Map<LocalDate, Integer>> doneOn(Map<UUID, Set<LocalDate>> occurrences) {
        return occurrences.isEmpty() ? Map.of() : checks.counts(occurrences);
    }
}
