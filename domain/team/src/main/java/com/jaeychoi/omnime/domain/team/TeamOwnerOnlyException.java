package com.jaeychoi.omnime.domain.team;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 모임장만 할 수 있는 일을 멤버이 하려 했다(403). */
public class TeamOwnerOnlyException extends DomainException {

    public TeamOwnerOnlyException(UUID teamId) {
        super("only the owner can do this in team " + teamId);
    }
}
