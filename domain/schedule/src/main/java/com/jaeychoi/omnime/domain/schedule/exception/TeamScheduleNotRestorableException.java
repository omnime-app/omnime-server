package com.jaeychoi.omnime.domain.schedule.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 지운 모임 일정을 되살리려 했는데 돌아갈 모임이 없다(모임이 끝났거나 주인이 모임을 나갔다). 일정의 상태와 맞지 않아 409다. */
public class TeamScheduleNotRestorableException extends DomainException {

    public TeamScheduleNotRestorableException(UUID scheduleId) {
        super("Team schedule cannot be restored because its team is no longer available to its owner: " + scheduleId);
    }
}
