package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 기간 조회의 {@code [from, to)} 폭이 허용 상한을 넘는 경우다. */
public class ScheduleRangeTooLargeException extends DomainException {

    public ScheduleRangeTooLargeException(int maxDays) {
        super("Range must not exceed " + maxDays + " days");
    }
}
