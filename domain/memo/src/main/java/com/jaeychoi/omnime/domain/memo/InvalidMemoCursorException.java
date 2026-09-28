package com.jaeychoi.omnime.domain.memo;

import com.jaeychoi.omnime.support.common.DomainException;

/** 우리가 준 적 없는 커서다. 400으로 매핑된다. */
public class InvalidMemoCursorException extends DomainException {

    public InvalidMemoCursorException(String cursor, Throwable cause) {
        super("Invalid memo cursor: " + cursor, cause);
    }
}
