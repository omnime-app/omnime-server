package com.jaeychoi.omnime.domain.team.invite;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 내보내졌거나 가입이 거절되어 이 회차 초대로는 들어올 수 없다(403). 모임장이 새 초대를 만들면 그것으로는 들어올 수 있다. */
public class TeamInviteDeniedException extends DomainException {

    public TeamInviteDeniedException(UUID teamId, int generation) {
        super("denied for invite generation " + generation + " of team " + teamId);
    }
}
