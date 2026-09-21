package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidScheduleStepTitleException extends DomainException {

    public InvalidScheduleStepTitleException(String title) {
        super("Invalid schedule step title: " + title);
    }
}
