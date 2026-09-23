package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

public class ScheduleStepTitleTooLongException extends DomainException {

    public ScheduleStepTitleTooLongException(int limit) {
        super("A schedule step title can be at most " + limit + " characters");
    }
}
