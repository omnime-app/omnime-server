package com.jaeychoi.omnime.domain.notification;

import com.jaeychoi.omnime.support.common.DomainException;

/** 토큰 값 자체는 메시지에 넣지 않는다. 예외 메시지는 로그와 응답 양쪽으로 나간다. */
public class InvalidDeviceTokenException extends DomainException {

    public InvalidDeviceTokenException(String reason) {
        super("Invalid device token: " + reason);
    }
}
