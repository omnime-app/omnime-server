package com.jaeychoi.omnime.domain.team.join;

/** 초대로 들어갈 수 없는 까닭. 이 차례대로 본다 — 앞의 것이 걸리면 뒤의 것은 보지 않는다. */
public enum JoinBlockedReason {
    /** 내가 차단한 사람이 모임장이다(L3). 차단을 풀어야 들어갈 수 있다. */
    TEAM_OWNER_BLOCKED,
    /** 초대가 꺼졌거나 기간이 지났다. */
    INVITE_GONE,
    /** 끝났거나 삭제 대기인 모임이다. */
    TEAM_ENDED,
    /** 내보내졌거나 가입이 거절되어 이 회차로는 들어올 수 없다. */
    DENIED,
    /** 멤버 자리가 다 찼다(모임장의 요금제). 신청도 막는다 — 받을 수 없으니. */
    TEAM_FULL,
    /** 내 모임 수가 한도다(내 요금제). */
    TEAM_LIMIT
}
