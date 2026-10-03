package com.jaeychoi.omnime.domain.team.join;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 가입 신청이 이미 정해졌다(409) — 받았거나 거절했거나 취소했거나, 모임이 끝나며 닫혔다. 없는 신청·남의 신청과 가른다: 앱은
 * 목록을 새로 읽으면 된다.
 */
public class TeamJoinRequestDecidedException extends DomainException {

    private final JoinRequestStatus status;

    public TeamJoinRequestDecidedException(UUID requestId, JoinRequestStatus status) {
        super("team join request " + requestId + " is already " + status);
        this.status = status;
    }

    public JoinRequestStatus status() {
        return status;
    }
}
