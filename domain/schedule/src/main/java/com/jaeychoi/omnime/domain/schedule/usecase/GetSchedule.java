package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetSchedule {

    private final ScheduleRepository schedules;

    public Schedule byIdForUser(UUID userId, UUID id) {
        return schedules.findByIdAndUserId(id, userId).orElseThrow(() -> new ScheduleNotFoundException(id));
    }
}
