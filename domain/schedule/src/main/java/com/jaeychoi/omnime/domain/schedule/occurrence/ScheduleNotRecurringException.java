package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 회차 예외는 반복 계열에만 둔다. 반복하지 않는 일정(며칠째 기념일 포함)은 그 일정 자체를 고친다. */
public class ScheduleNotRecurringException extends DomainException {

    public ScheduleNotRecurringException(UUID scheduleId) {
        super("Schedule does not recur: " + scheduleId);
    }
}
