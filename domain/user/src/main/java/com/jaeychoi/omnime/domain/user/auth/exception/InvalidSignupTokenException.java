package com.jaeychoi.omnime.domain.user.auth.exception;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidSignupTokenException extends DomainException {

    public InvalidSignupTokenException(String message) {
        super(message);
    }

    public InvalidSignupTokenException(String message, Throwable cause) {
        super(message, cause);
    }
}
