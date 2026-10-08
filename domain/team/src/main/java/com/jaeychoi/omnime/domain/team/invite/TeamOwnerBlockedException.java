package com.jaeychoi.omnime.domain.team.invite;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 내가 차단한 사람이 모임장인 모임에 들어가려 했다(L3). HTTP 403 {@code TEAM_OWNER_BLOCKED} — 차단을 풀어야 들어갈 수 있다. */
public class TeamOwnerBlockedException extends DomainException {

    public TeamOwnerBlockedException(UUID teamId) {
        super("The owner of team " + teamId + " is blocked by the joining user");
    }
}
