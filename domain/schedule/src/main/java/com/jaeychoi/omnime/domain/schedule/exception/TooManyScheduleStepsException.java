package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

public class TooManyScheduleStepsException extends DomainException {

    public TooManyScheduleStepsException(int limit) {
        super("A schedule can hold at most " + limit + " steps");
    }
}
