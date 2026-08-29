package com.jaeychoi.omnime.domain.schedule;

import java.util.UUID;

public class GetSchedule {

    private final ScheduleRepository schedules;

    public GetSchedule(ScheduleRepository schedules) {
        this.schedules = schedules;
    }

    public Schedule byIdForUser(UUID userId, UUID id) {
        return schedules.findByIdAndUserId(id, userId).orElseThrow(() -> new ScheduleNotFoundException(id));
    }
}
