package com.jaeychoi.omnime.domain.integration.connection;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 제공자가 이 액세스 토큰으로는 안 된다고 답했다(401·403).
 *
 * <p>다시 시도해도 같은 답이므로 일시적 실패와 구분한다. 받는 쪽은 연동을 {@code NEEDS_RECONSENT}로
 * 내리고 사용자에게 다시 연결하라고 보여 준다.
 */
public class IntegrationAccessTokenRejectedException extends DomainException {

    public IntegrationAccessTokenRejectedException(String message) {
        super(message);
    }

    public IntegrationAccessTokenRejectedException(String message, Throwable cause) {
        super(message, cause);
    }
}
