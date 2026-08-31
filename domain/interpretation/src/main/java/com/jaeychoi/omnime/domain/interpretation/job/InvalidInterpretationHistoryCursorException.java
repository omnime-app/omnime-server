package com.jaeychoi.omnime.domain.interpretation.job;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidInterpretationHistoryCursorException extends DomainException {

    public InvalidInterpretationHistoryCursorException(String cursor, Throwable cause) {
        super("Invalid interpretation history cursor: " + cursor, cause);
    }
}
