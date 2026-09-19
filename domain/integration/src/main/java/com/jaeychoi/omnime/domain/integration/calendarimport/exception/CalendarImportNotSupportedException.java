package com.jaeychoi.omnime.domain.integration.calendarimport.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 서버가 가져오기를 하지 않는 제공자다. 애플 로컬 캘린더처럼 기기가 읽는 제공자도 여기에 걸린다. */
public class CalendarImportNotSupportedException extends DomainException {

    public CalendarImportNotSupportedException(String providerKey) {
        super("Calendar import is not supported for provider: " + providerKey);
    }
}
