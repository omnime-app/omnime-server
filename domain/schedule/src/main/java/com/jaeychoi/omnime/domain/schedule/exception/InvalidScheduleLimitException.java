package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedules;
import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidScheduleLimitException extends DomainException {

    public InvalidScheduleLimitException(int limit) {
        super("limit must be between 1 and " + ListSchedules.MAX_LIMIT + ": " + limit);
    }
}
