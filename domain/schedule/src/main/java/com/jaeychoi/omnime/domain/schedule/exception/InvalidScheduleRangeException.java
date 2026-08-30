package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 기간 조회의 {@code to}가 {@code from}보다 뒤가 아닌 경우다. */
public class InvalidScheduleRangeException extends DomainException {

    public InvalidScheduleRangeException() {
        super("to must be after from");
    }
}
