package com.jaeychoi.omnime.domain.team.invite;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 초대 코드를 너무 많이 틀렸다(429). 기간이 지나면 다시 넣을 수 있다. 토큰에는 걸리지 않는다. */
public class TeamInviteCodeAttemptsException extends DomainException {

    public TeamInviteCodeAttemptsException(UUID userId) {
        super("too many wrong invite codes from user " + userId);
    }
}
