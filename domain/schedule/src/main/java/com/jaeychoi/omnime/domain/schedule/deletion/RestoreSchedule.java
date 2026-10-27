package com.jaeychoi.omnime.domain.schedule.deletion;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;

import lombok.RequiredArgsConstructor;

/** 지운 일정을 되살린다(Omni의 되살리기 카드·제안 되돌리기). 없거나 남의 것이면 없는 일정이다 — 가르지 않는다. */
@RequiredArgsConstructor
public class RestoreSchedule {

    private final DeletedSchedules deleted;

    public UUID restore(UUID ownerId, UUID scheduleId) {
        if (!deleted.restore(ownerId, scheduleId)) {
            throw new ScheduleNotFoundException(scheduleId);
        }
        return scheduleId;
    }
}
