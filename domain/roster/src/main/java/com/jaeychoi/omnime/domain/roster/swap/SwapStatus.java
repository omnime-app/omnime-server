package com.jaeychoi.omnime.domain.roster.swap;

/**
 * 근무 바꾸기 요청의 상태(근무 바꾸기 서버 설계 1절). 열린 것은 둘이고 나머지는 닫힌 것이다 — 닫힌 요청은 지우지 않는다(W3).
 *
 * <pre>
 * PENDING_ACCEPT ──수락──▶ PENDING_APPROVAL ──승인──▶ APPLIED
 *        │                        │
 *        │  (모임장 승인을 끈 근무표·모임장이 걸린 요청은 수락하면 바로 APPLIED)
 *        ├─ 거절 ▶ DECLINED      ├─ 거절 ▶ REJECTED
 *        ├─ 취소 ▶ CANCELLED     ├─ 취소 ▶ CANCELLED
 *        ├─ 마감 ▶ EXPIRED       ├─ 마감 ▶ EXPIRED
 *        └─ 칸이 바뀜·떠남 ▶ STALE └─ 칸이 바뀜·떠남 ▶ STALE
 * </pre>
 */
public enum SwapStatus {
    /** 상대의 수락을 기다린다. */
    PENDING_ACCEPT,
    /** 상대가 수락했고 모임장의 승인을 기다린다. */
    PENDING_APPROVAL,
    /** 근무표와 두 사람 캘린더에 반영됐다. */
    APPLIED,
    /** 상대가 거절했다. */
    DECLINED,
    /** 모임장이 거절했다. */
    REJECTED,
    /** 요청한 사람(수락 뒤에는 상대도)이 취소했다. */
    CANCELLED,
    /** 마감(가장 이른 근무 시작 − 바꿀 수 있는 때)이 지났다. */
    EXPIRED,
    /** 그사이 근무표가 바뀌었거나 사람이 떠나 더는 맞지 않는다 — "근무표가 바뀌어 근무 바꾸기가 닫혔어요." */
    STALE;

    /** 열린 요청 — 한 근무에 하나뿐이다(W4). */
    public boolean open() {
        return this == PENDING_ACCEPT || this == PENDING_APPROVAL;
    }
}
