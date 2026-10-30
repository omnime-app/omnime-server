package com.jaeychoi.omnime.domain.roster.solve;

/** 누가 계산을 시작했나. */
public enum RunTrigger {
    /** 모임장이 앱에서. */
    OWNER,
    /** 신청 마감(정기 작업이나 모임장의 "지금 근무표 만들기")이 저절로(Q4). */
    REQUESTS_CLOSED
}
