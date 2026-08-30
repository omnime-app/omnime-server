package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 반복 종료 시각이 첫 회차의 시작보다 앞선 경우다. */
public class InvalidRecurrenceEndAtException extends DomainException {

    public InvalidRecurrenceEndAtException() {
        super("recurrenceEndAt must not be before startAt");
    }
}
