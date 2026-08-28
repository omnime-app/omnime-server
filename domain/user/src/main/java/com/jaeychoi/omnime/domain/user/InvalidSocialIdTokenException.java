package com.jaeychoi.omnime.domain.user;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidSocialIdTokenException extends DomainException {

    public InvalidSocialIdTokenException(String message) {
        super(message);
    }

    public InvalidSocialIdTokenException(String message, Throwable cause) {
        super(message, cause);
    }
}
