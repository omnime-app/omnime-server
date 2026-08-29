package com.jaeychoi.omnime.domain.schedule;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidScheduleLimitException extends DomainException {

    public InvalidScheduleLimitException(int limit) {
        super("limit must be between 1 and " + ListSchedules.MAX_LIMIT + ": " + limit);
    }
}
