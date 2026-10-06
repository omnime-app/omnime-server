package com.jaeychoi.omnime.domain.team.manage;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 되살릴 수 없다(409) — 삭제 대기가 아니거나 7일이 지났다. */
public class TeamNotRestorableException extends DomainException {

    public TeamNotRestorableException(UUID teamId) {
        super("team " + teamId + " cannot be restored");
    }
}
