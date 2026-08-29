package com.jaeychoi.omnime.domain.schedule;

import java.util.UUID;

public class CreateSchedule {

    private final ScheduleRepository schedules;

    public CreateSchedule(ScheduleRepository schedules) {
        this.schedules = schedules;
    }

    public Schedule create(UUID userId, NewSchedule input) {
        return schedules.save(Schedule.create(userId, input));
    }
}
