package com.jaeychoi.omnime.domain.integration.calendarimport.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 외부 캘린더에 닿지 못했거나 알아볼 수 없는 응답이 왔다. 자격 문제가 아니므로 다시 시도하면 된다. */
public class ExternalCalendarUnavailableException extends DomainException {

    public ExternalCalendarUnavailableException(String message) {
        super(message);
    }

    public ExternalCalendarUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
