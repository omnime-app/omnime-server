package com.jaeychoi.omnime.domain.team.join;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 가입 신청이 없다(404). 다른 모임의 신청, 남의 신청도 이것이다. 이미 정해진 신청은 {@link TeamJoinRequestDecidedException}. */
public class TeamJoinRequestNotFoundException extends DomainException {

    public TeamJoinRequestNotFoundException(UUID requestId) {
        super("team join request not found: " + requestId);
    }
}
