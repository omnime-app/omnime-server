package com.jaeychoi.omnime.domain.schedule;

import java.util.UUID;

public class UpdateSchedule {

    private final ScheduleRepository schedules;

    public UpdateSchedule(ScheduleRepository schedules) {
        this.schedules = schedules;
    }

    public Schedule update(UUID userId, UUID id, ScheduleUpdate update) {
        Schedule current = schedules.findByIdAndUserId(id, userId).orElseThrow(() -> new ScheduleNotFoundException(id));
        return schedules.save(current.applying(update));
    }
}
