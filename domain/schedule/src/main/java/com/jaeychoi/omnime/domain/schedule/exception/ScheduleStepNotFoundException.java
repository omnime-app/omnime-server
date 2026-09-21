package com.jaeychoi.omnime.domain.schedule.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

public class ScheduleStepNotFoundException extends DomainException {

    public ScheduleStepNotFoundException(UUID stepId) {
        super("Schedule step not found: " + stepId);
    }
}
