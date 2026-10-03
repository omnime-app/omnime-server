package com.jaeychoi.omnime.domain.team.join;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 기다리는 가입 신청이 없다(404). 이미 받거나 거절하거나 취소한 신청, 남의 신청도 이것이다. */
public class TeamJoinRequestNotFoundException extends DomainException {

    public TeamJoinRequestNotFoundException(UUID requestId) {
        super("pending team join request not found: " + requestId);
    }
}
