package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class DeleteSchedule {

    private final ScheduleRepository schedules;

    public void delete(UUID userId, UUID id) {
        Schedule current = schedules.findByIdAndUserId(id, userId).orElseThrow(() -> new ScheduleNotFoundException(id));
        schedules.deleteById(current.id());
    }
}
