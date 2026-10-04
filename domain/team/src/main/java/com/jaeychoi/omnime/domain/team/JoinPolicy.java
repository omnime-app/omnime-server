package com.jaeychoi.omnime.domain.team;

/** 초대로 들어오는 방식. */
public enum JoinPolicy {
    /** 바로 들어온다. */
    AUTO,
    /** 가입 신청을 남기고 모임장이 받으면 들어온다. 새 모임의 기본값이다. */
    APPROVAL
}
