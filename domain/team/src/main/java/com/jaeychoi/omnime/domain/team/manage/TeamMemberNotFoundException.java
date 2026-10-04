package com.jaeychoi.omnime.domain.team.manage;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 내보내거나 모임장을 넘길 사람이 이 모임의 멤버이 아니다(404). */
public class TeamMemberNotFoundException extends DomainException {

    public TeamMemberNotFoundException(UUID teamId, UUID userId) {
        super("user " + userId + " is not a member of team " + teamId);
    }
}
