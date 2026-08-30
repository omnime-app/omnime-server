package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** {@code timezone}이 유효한 {@link java.time.ZoneId}가 아닌 경우다. */
public class InvalidTimezoneException extends DomainException {

    public InvalidTimezoneException(String timezone, Throwable cause) {
        super("Invalid timezone: " + timezone, cause);
    }
}
