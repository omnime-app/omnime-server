package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidAnniversarySinceYearException extends DomainException {

    public InvalidAnniversarySinceYearException(Integer year) {
        super("Anniversary since-year must be 1900..2999: " + year);
    }
}
