package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** {@code allDay}가 false인데 {@code endAt}이 없는 경우다. */
public class ScheduleEndAtRequiredException extends DomainException {

    public ScheduleEndAtRequiredException() {
        super("endAt is required when allDay is false");
    }
}
