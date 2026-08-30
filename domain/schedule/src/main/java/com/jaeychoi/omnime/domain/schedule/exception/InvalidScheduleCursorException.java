package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 클라이언트가 준 커서 문자열이 우리가 만든 형식이 아니거나 디코딩에 실패한 경우다. */
public class InvalidScheduleCursorException extends DomainException {

    public InvalidScheduleCursorException(String cursor) {
        super("Invalid cursor: " + cursor);
    }

    public InvalidScheduleCursorException(String cursor, Throwable cause) {
        super("Invalid cursor: " + cursor, cause);
    }
}
