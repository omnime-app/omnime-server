package com.jaeychoi.omnime.domain.user.auth.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 복구 토큰이 유효하지 않거나, 토큰이 가리키는 계정이 더 이상 복구할 수 없는 상태다. */
public class InvalidRestoreTokenException extends DomainException {

    public InvalidRestoreTokenException(String message) {
        super(message);
    }

    public InvalidRestoreTokenException(String message, Throwable cause) {
        super(message, cause);
    }
}
