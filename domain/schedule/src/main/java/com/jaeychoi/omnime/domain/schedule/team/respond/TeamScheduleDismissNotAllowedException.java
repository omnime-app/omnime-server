package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** "관심 없음"으로 둘 수 없다(409) — 신청 가능 자리({@link com.jaeychoi.omnime.domain.schedule.team.MyPlace#CAN_APPLY})가 아니다. */
public class TeamScheduleDismissNotAllowedException extends DomainException {

    public TeamScheduleDismissNotAllowedException(UUID scheduleId, String why) {
        super("cannot dismiss schedule " + scheduleId + ": " + why);
    }
}
