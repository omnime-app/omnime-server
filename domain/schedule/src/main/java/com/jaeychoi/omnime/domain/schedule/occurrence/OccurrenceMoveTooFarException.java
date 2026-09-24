package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;

import com.jaeychoi.omnime.support.common.DomainException;

/** 회차를 원래 날짜에서 {@value #MAX_DAYS}일보다 멀리 옮기려 했다. 그만큼 먼 날이면 다른 일정이다. */
public class OccurrenceMoveTooFarException extends DomainException {

    public static final int MAX_DAYS = 366;

    public OccurrenceMoveTooFarException(LocalDate originalDate, LocalDate movedTo) {
        super("An occurrence can move at most " + MAX_DAYS + " days: " + originalDate + " -> " + movedTo);
    }
}
