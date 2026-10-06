package com.jaeychoi.omnime.domain.team.join;

public enum JoinOutcome {
    /** 바로 들어왔다. */
    JOINED,
    /** 가입 신청을 남겼다. */
    REQUESTED,
    ALREADY_MEMBER,
    ALREADY_REQUESTED
}
