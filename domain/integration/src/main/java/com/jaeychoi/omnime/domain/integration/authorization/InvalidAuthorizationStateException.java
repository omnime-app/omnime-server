package com.jaeychoi.omnime.domain.integration.authorization;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 콜백의 {@code state}가 없거나, 이미 썼거나, 만료됐거나, 다른 사용자의 것이다.
 *
 * <p>어느 쪽인지 메시지로 구분하지 않는다. 구분해 주면 남의 state를 넣어 보며 존재를 알아낼 수 있다.
 */
public class InvalidAuthorizationStateException extends DomainException {

    public InvalidAuthorizationStateException() {
        super("Authorization state is unknown, already used, or expired");
    }
}
