package com.jaeychoi.omnime.domain.schedule.deletion;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 지운 일정 하나. 되살리기를 고르는 데 필요한 칸만 든다. */
public record DeletedSchedule(
        UUID id,
        UUID ownerId,
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        String location,
        boolean repeats,
        Instant deletedAt,
        ScheduleDeletedVia via) {}
