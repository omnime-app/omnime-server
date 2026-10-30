package com.jaeychoi.omnime.domain.roster;

/** 배정 방식. */
public enum RosterMode {
    /** 모임장이 표에 직접 칠한다. */
    DIRECT,
    /** 멤버에게 신청을 받는다. 마감하면 계산이 저절로 돌고(Q4) 대안 고르기로 간다. */
    REQUESTS
}
