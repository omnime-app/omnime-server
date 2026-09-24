package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 계열 하나에 둘 수 있는 회차 예외를 넘는다({@link OccurrenceOverrides#MAX_PER_SERIES}). */
public class TooManyOccurrenceOverridesException extends DomainException {

    public TooManyOccurrenceOverridesException(UUID scheduleId) {
        super("Schedule " + scheduleId + " already has " + OccurrenceOverrides.MAX_PER_SERIES
                + " occurrence overrides");
    }
}
