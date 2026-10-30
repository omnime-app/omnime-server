package com.jaeychoi.omnime.domain.roster.solve;

/** 누가 계산을 시작했나. */
public enum RunTrigger {
    /** 모임장이 앱에서. */
    OWNER,
    /** 신청 마감(정기 작업이나 모임장의 "지금 근무표 만들기")이 저절로(Q4). */
    REQUESTS_CLOSED,
    /** 대안 고르기에서 물어보기를 수락해 저절로 — 수락한 칸을 고정하고 다시 계산한다(화면 4-1 ② "응답이 오면 다시 계산"). */
    ASK_ACCEPTED
}
