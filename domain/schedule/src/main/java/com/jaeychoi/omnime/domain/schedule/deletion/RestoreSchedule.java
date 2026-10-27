package com.jaeychoi.omnime.domain.schedule.deletion;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.TeamScheduleNotRestorableException;

import lombok.RequiredArgsConstructor;

/**
 * 지운 일정을 되살린다(Omni의 되살리기 카드). 없거나 남의 것이면 없는 일정이다 — 가르지 않는다. 돌아갈 모임이 없는 모임 일정은
 * {@link TeamScheduleNotRestorableException}이다.
 */
@RequiredArgsConstructor
public class RestoreSchedule {

    private final DeletedSchedules deleted;

    public UUID restore(UUID ownerId, UUID scheduleId) {
        return switch (deleted.restore(ownerId, scheduleId)) {
            case RESTORED -> scheduleId;
            case NOT_FOUND -> throw new ScheduleNotFoundException(scheduleId);
            case TEAM_UNAVAILABLE -> throw new TeamScheduleNotRestorableException(scheduleId);
        };
    }
}
