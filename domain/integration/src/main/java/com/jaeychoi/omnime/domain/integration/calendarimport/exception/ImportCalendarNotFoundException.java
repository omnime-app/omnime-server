package com.jaeychoi.omnime.domain.integration.calendarimport.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 로그인은 됐지만 가져올 캘린더(네이버 예약)가 계정에 없다. 네이버는 예약을 한 번이라도 해야 그
 * 캘린더를 만드는 것으로 보인다. 자격 문제와 구분해야 앱이 "비밀번호를 확인하세요"를 잘못 띄우지 않는다.
 */
public class ImportCalendarNotFoundException extends DomainException {

    public ImportCalendarNotFoundException(String providerKey) {
        super("No calendar to import in the account: " + providerKey);
    }
}
