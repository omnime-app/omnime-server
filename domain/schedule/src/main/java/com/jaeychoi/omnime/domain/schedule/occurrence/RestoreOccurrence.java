package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;

import lombok.RequiredArgsConstructor;

/** 회차 하나를 원래대로 돌린다 — 예외를 없애거나, 되돌리기 사본의 예외로 되돌려 놓는다. */
@RequiredArgsConstructor
public class RestoreOccurrence {

    private final ScheduleOccurrenceOverrides overrides;

    /**
     * 예외 행을 지운다(DELETE /v1/schedules/{id}/occurrences/{date}/override). 없으면 그대로 성공이다 — 바라던 상태다. 날짜가
     * 지금 규칙의 회차가 아니어도 지울 것이 없을 뿐 성공이다. 기한이 없다.
     */
    public ScheduleOccurrenceOverrides.Written restore(UUID userId, UUID scheduleId, LocalDate date) {
        return overrides
                .write(scheduleId, userId, date, (schedule, current) -> Optional.empty())
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    /**
     * 그 회차의 예외를 {@code previous}로 되돌려 놓는다(없었으면 예외를 없앤다). AI로 지운 회차의 되돌리기가 쓴다. 그 사이
     * 규칙이 바뀌어 날짜가 회차가 아니면 {@link OccurrenceNotFoundException}이다.
     */
    public ScheduleOccurrenceOverrides.Written restoreTo(
            UUID userId, UUID scheduleId, LocalDate date, Optional<OccurrenceOverride> previous, ZoneId zone) {
        return overrides
                .write(scheduleId, userId, date, (schedule, current) -> {
                    if (!ScheduleOccurrences.of(schedule, zone, current).startsOn(date)) {
                        throw new OccurrenceNotFoundException(scheduleId, date);
                    }
                    return previous;
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }
}
