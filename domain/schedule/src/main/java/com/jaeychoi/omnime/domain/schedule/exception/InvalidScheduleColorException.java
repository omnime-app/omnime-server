package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidScheduleColorException extends DomainException {

    public InvalidScheduleColorException(String color) {
        super("Schedule color must be #RRGGBB: " + color);
    }
}
