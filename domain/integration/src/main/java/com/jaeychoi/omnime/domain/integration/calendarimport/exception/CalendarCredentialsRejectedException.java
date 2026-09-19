package com.jaeychoi.omnime.domain.integration.calendarimport.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 외부 캘린더가 자격을 거절했다. 네이버에서 가장 흔한 원인은 애플리케이션 비밀번호 대신 로그인
 * 비밀번호를 넣은 것이고, 그다음은 사용자가 애플리케이션 비밀번호를 지운 것이다. 다시 연결해야 풀린다.
 */
public class CalendarCredentialsRejectedException extends DomainException {

    public CalendarCredentialsRejectedException(String providerKey) {
        super("External calendar rejected the credentials: " + providerKey);
    }
}
