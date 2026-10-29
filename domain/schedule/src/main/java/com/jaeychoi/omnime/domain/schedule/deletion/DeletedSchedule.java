package com.jaeychoi.omnime.domain.schedule.deletion;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 지운 일정 하나. 되살리기를 고르는 데 필요한 칸만 든다.
 *
 * @param teamUnavailable 모임 일정인데 돌아갈 모임이 없다({@link RestoreOutcome#TEAM_UNAVAILABLE}) — 되살릴 수 없다
 * @param reachesOthers 모임 일정이거나 함께하던 사람이 있다 — 되살리면 그 사람들의 달력에도 다시 나타난다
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
        boolean teamUnavailable,
        boolean reachesOthers) {

    /** 나만의 일정이었던 지운 일정. */
    public DeletedSchedule(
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
            boolean teamUnavailable) {
        this(id, ownerId, title, startAt, endAt, allDay, location, repeats, deletedAt, via, teamUnavailable, false);
    }
}
