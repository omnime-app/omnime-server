package com.jaeychoi.omnime.domain.team.manage;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 멤버이 남아 있는 모임장은 나갈 수 없다(409). 모임장을 넘기거나 모임을 삭제한다. */
public class OwnerCannotLeaveTeamException extends DomainException {

    public OwnerCannotLeaveTeamException(UUID teamId) {
        super("the owner cannot leave team " + teamId + " while other members remain");
    }
}
