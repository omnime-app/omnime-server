package com.jaeychoi.omnime.domain.admin.team;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 모임이 없다(완전 삭제됨). HTTP 404. */
public class AdminTeamNotFoundException extends DomainException {

    public AdminTeamNotFoundException(UUID teamId) {
        super("Team not found: " + teamId);
    }
}
