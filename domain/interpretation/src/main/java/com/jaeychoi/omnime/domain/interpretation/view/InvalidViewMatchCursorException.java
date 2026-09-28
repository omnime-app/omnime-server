package com.jaeychoi.omnime.domain.interpretation.view;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidViewMatchCursorException extends DomainException {

    public InvalidViewMatchCursorException(String cursor, Throwable cause) {
        super("Invalid calendar view cursor: " + cursor, cause);
    }
}
