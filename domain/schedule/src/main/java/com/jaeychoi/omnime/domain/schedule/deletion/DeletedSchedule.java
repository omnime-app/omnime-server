package com.jaeychoi.omnime.domain.schedule.deletion;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 지운 일정 하나. 되살리기를 고르는 데 필요한 칸만 든다.
 *
 * @param teamUnavailable 모임 일정인데 돌아갈 모임이 없다({@link RestoreOutcome#TEAM_UNAVAILABLE}) — 되살릴 수 없다
 */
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
        ScheduleDeletedVia via,
        boolean teamUnavailable) {}
