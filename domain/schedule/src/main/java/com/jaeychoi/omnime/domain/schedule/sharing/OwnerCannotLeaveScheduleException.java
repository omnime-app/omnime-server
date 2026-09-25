package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 소유자는 자기 일정에서 나갈 수 없다(409). 소유자에게 "나가기"는 곧 삭제이고, 그것은 삭제로 한다. */
public class OwnerCannotLeaveScheduleException extends DomainException {

    public OwnerCannotLeaveScheduleException(UUID scheduleId) {
        super("the owner cannot leave schedule " + scheduleId);
    }
}
