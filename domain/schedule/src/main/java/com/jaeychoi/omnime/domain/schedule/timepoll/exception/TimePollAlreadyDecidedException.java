package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 이미 정해 일정이 된 투표다(409). 두 번 정하거나 정한 뒤 마감·그만두기를 하지 않는다. */
public class TimePollAlreadyDecidedException extends DomainException {

    private final UUID scheduleId;

    public TimePollAlreadyDecidedException(UUID pollId, UUID scheduleId) {
        super("time poll " + pollId + " is already decided");
        this.scheduleId = scheduleId;
    }

    /** 정할 때 만든 일정. */
    public UUID scheduleId() {
        return scheduleId;
    }
}
