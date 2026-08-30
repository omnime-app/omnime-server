package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** {@code endAt}이 {@code startAt}보다 앞선 경우다. 같은 시각은 허용한다. */
public class InvalidScheduleTimeRangeException extends DomainException {

    public InvalidScheduleTimeRangeException() {
        super("endAt must not be before startAt");
    }
}
