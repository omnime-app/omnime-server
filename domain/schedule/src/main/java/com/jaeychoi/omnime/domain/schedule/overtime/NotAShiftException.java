package com.jaeychoi.omnime.domain.schedule.overtime;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무가 아닌 일정에 연장을 남기려 했다. 연장은 개인 근무와 모임 근무에만 붙는다. */
public class NotAShiftException extends DomainException {

    public NotAShiftException(UUID scheduleId) {
        super("Overtime belongs to a shift only: " + scheduleId);
    }
}
