package com.jaeychoi.omnime.domain.team.invite;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 토큰·코드가 없다(404). 새 초대로 바뀐 옛 토큰·코드도, 지워진 모임의 것도 이것이다. */
public class TeamInviteNotFoundException extends DomainException {

    public TeamInviteNotFoundException() {
        super("team invite not found");
    }
}
