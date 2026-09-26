package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 사람은 이 일정에 함께하고 있지 않다(404). 이미 나갔거나 빠졌다. 소유자는 멤버가 아니라 여기로 온다. */
public class ScheduleMemberNotFoundException extends DomainException {

    public ScheduleMemberNotFoundException(UUID scheduleId, UUID userId) {
        super("user " + userId + " is not a member of schedule " + scheduleId);
    }
}
