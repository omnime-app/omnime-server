package com.jaeychoi.omnime.domain.integration.connection;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 제공자가 리프레시 토큰 자체를 거절했다({@code invalid_grant}). 다시 시도해도 같은 답이 온다.
 *
 * <p>일시적 실패(타임아웃, 5xx)와 반드시 구분한다. 섞으면 제공자가 잠깐 흔들렸을 뿐인데 멀쩡한
 * 연동을 재동의 상태로 떨어뜨리게 된다.
 */
public class IntegrationRefreshRejectedException extends DomainException {

    public IntegrationRefreshRejectedException(String message) {
        super(message);
    }

    public IntegrationRefreshRejectedException(String message, Throwable cause) {
        super(message, cause);
    }
}
