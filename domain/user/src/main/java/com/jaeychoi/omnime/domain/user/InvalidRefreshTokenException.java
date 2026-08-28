package com.jaeychoi.omnime.domain.user;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidRefreshTokenException extends DomainException {

    public InvalidRefreshTokenException(String message) {
        super(message);
    }
}
