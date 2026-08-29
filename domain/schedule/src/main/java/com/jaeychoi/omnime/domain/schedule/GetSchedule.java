package com.jaeychoi.omnime.domain.schedule;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetSchedule {

    private final ScheduleRepository schedules;

    public Schedule byIdForUser(UUID userId, UUID id) {
        return schedules.findByIdAndUserId(id, userId).orElseThrow(() -> new ScheduleNotFoundException(id));
    }
}
