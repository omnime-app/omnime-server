package com.jaeychoi.omnime.domain.schedule;

import com.jaeychoi.omnime.support.common.DomainException;

/** {@code endAt}이 {@code startAt}보다 뒤가 아닌 경우다. */
public class InvalidScheduleTimeRangeException extends DomainException {

    public InvalidScheduleTimeRangeException() {
        super("endAt must be after startAt");
    }
}
