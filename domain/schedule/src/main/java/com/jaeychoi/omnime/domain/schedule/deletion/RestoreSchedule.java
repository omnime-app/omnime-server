package com.jaeychoi.omnime.domain.schedule.deletion;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.TeamScheduleNotRestorableException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftAlreadyExistsException;

import lombok.RequiredArgsConstructor;

/**
 * 지운 일정을 되살린다(Omni의 되살리기 카드). 없거나 남의 것이면 없는 일정이다 — 가르지 않는다. 돌아갈 모임이 없는 모임 일정은
 * {@link TeamScheduleNotRestorableException}이다. 그날 같은 시간대 근무가 이미 다시 있는 개인 근무는 {@link ShiftAlreadyExistsException}(409
 * {@code SHIFT_ALREADY_EXISTS}, "이미 같은 근무가 있어 되살리지 못했어요.")이다.
 */
@RequiredArgsConstructor
public class RestoreSchedule {

    private final DeletedSchedules deleted;

    public UUID restore(UUID ownerId, UUID scheduleId) {
        return switch (deleted.restore(ownerId, scheduleId)) {
            case RESTORED -> scheduleId;
            case NOT_FOUND -> throw new ScheduleNotFoundException(scheduleId);
            case TEAM_UNAVAILABLE -> throw new TeamScheduleNotRestorableException(scheduleId);
            case SHIFT_TAKEN -> throw ShiftAlreadyExistsException.onRestore();
        };
    }
}
