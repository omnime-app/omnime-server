package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/** 체크를 되돌린다. 없던 것을 지워도 성공이다 — 원하던 상태가 이미 되어 있다. */
@RequiredArgsConstructor
public class UncompleteScheduleOccurrence {

    private final ScheduleRepository schedules;
    private final ScheduleCompletions completions;

    public void uncomplete(UUID userId, UUID scheduleId, LocalDate occurredOn) {
        if (schedules.findByIdAndUserId(scheduleId, userId).isEmpty()) {
            throw new ScheduleNotFoundException(scheduleId);
        }
        completions.uncomplete(scheduleId, occurredOn);
    }
}
