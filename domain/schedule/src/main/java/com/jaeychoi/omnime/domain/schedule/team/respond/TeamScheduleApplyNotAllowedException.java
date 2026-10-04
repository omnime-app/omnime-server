package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 참여를 신청하거나 신청을 취소할 수 없다(409) — 신청 가능 자리가 아니다(신청이 거절된 적 있음·신청을 받지 않는 일정·요청을 받음·이미
 * 참여 중·기념일), 일정이 이미 지났다, 기다리는 신청이 없는데 취소했다.
 */
public class TeamScheduleApplyNotAllowedException extends DomainException {

    public TeamScheduleApplyNotAllowedException(UUID scheduleId, String why) {
        super("cannot apply to schedule " + scheduleId + ": " + why);
    }
}
