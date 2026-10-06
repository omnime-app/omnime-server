package com.jaeychoi.omnime.domain.team.invite;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 초대가 있었지만 꺼졌거나 기간이 지났다(410). */
public class TeamInviteGoneException extends DomainException {

    private final Reason reason;

    public enum Reason {
        EXPIRED,
        REVOKED
    }

    public TeamInviteGoneException(UUID teamId, Reason reason) {
        super("the invite of team " + teamId + " is " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
