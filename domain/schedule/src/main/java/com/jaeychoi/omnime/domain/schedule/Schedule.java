package com.jaeychoi.omnime.domain.schedule;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Schedule(
        UUID id,
        UUID userId,
        String title,
        String description,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        String timezone,
        String location,
        ScheduleStatus status) {
    public static Schedule create(UUID userId, String title, OffsetDateTime startAt, String timezone) {
        return new Schedule(
                UUID.randomUUID(), userId, title, null, startAt, null, timezone, null, ScheduleStatus.ACTIVE);
    }
}
