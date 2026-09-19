package com.jaeychoi.omnime.domain.integration.calendarimport.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 제공자로 연결한 가져오기 계정이 없다. 연결하지 않았거나 이미 끊었다. */
public class CalendarAccountNotFoundException extends DomainException {

    public CalendarAccountNotFoundException(String providerKey) {
        super("No calendar import account for provider: " + providerKey);
    }
}
