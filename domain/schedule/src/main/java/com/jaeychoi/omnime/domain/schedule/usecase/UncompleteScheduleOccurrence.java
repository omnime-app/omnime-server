package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/** 체크를 되돌린다. 없던 것을 지워도 성공이다 — 원하던 상태가 이미 되어 있다. */
@RequiredArgsConstructor
public class UncompleteScheduleOccurrence {

    private final ScheduleRepository schedules;
    private final ScheduleCompletions completions;
    private final ScheduleOccurrenceOverrides overrides;

    public void uncomplete(UUID userId, UUID scheduleId, LocalDate occurredOn) {
        Schedule schedule = requireOwned(userId, scheduleId);
        uncomplete(schedule, occurredOn, schedule.timezone());
    }

    /** 체크할 때와 같은 규칙으로 키를 맞춘다 — 옮긴 날짜로 온 되돌리기가 원래 날짜의 기록을 지운다. */
    public void uncomplete(UUID userId, UUID scheduleId, LocalDate occurredOn, ZoneId zone) {
        uncomplete(requireOwned(userId, scheduleId), occurredOn, zone);
    }

    private void uncomplete(Schedule schedule, LocalDate occurredOn, ZoneId zone) {
        completions.uncomplete(schedule.id(), overrides.completionKey(schedule, zone, occurredOn));
    }

    private Schedule requireOwned(UUID userId, UUID scheduleId) {
        return schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId))
                .requireUserWritable();
    }
}
