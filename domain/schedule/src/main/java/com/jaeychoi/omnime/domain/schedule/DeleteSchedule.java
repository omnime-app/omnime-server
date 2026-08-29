package com.jaeychoi.omnime.domain.schedule;

import java.util.UUID;

public class DeleteSchedule {

    private final ScheduleRepository schedules;

    public DeleteSchedule(ScheduleRepository schedules) {
        this.schedules = schedules;
    }

    public void delete(UUID userId, UUID id) {
        Schedule current = schedules.findByIdAndUserId(id, userId).orElseThrow(() -> new ScheduleNotFoundException(id));
        schedules.deleteById(current.id());
    }
}
