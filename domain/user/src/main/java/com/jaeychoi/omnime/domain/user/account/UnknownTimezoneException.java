package com.jaeychoi.omnime.domain.user.account;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 앱이 보낸 시간대를 알아볼 수 없다. 기기의 IANA 식별자(예: {@code Asia/Seoul})를 그대로 받는다.
 *
 * <p>일정의 시간대를 거르는 {@code domain:schedule}의 같은 뜻 예외와 이름을 나눈 이유는 모듈이 달라서다.
 * 사용자 모듈이 일정 모듈을 알게 만들 만한 일이 아니다.
 */
public class UnknownTimezoneException extends DomainException {

    public UnknownTimezoneException(String timezone) {
        super("알 수 없는 시간대입니다: " + timezone);
    }
}
