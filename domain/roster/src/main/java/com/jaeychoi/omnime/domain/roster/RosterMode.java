package com.jaeychoi.omnime.domain.roster;

/** 배정 방식. */
public enum RosterMode {
    /** 모임장이 표에 직접 칠한다. */
    DIRECT,
    /** 멤버에게 신청을 받는다. 마감 뒤 다듬기로 간다 — 계산(풀이기)은 다음 단계다. */
    REQUESTS
}
