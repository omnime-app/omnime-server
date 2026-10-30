package com.jaeychoi.omnime.domain.roster.view;

/** 카드의 상태 — 모임장은 근무표 상태 그대로, 근무할 멤버는 게시 전을 하나로 본다. */
public enum RosterCardState {
    /** 만드는 중(모임장). */
    DRAFT,
    /** 신청 받는 중. */
    REQUESTING,
    /** 대안 고르기(모임장). 대안 수가 함께 간다. */
    CHOOSING,
    /**
     * 계산 중(모임장) — 대안 다섯(FULL)이 대기·실행 중이다(신청을 닫은 뒤, 다듬기·게시 뒤의 다시 짜기). "근무표를 만들고 있어요…" 빈 칸만
     * 채우기·WHAT_IF는 카드를 바꾸지 않는다.
     */
    SOLVING,
    /** 계산이 근무표를 내지 못했다(모임장) — 부족한 칸·만들 수 없음·시간 초과·실패. 결과가 함께 간다. */
    SOLVE_FAILED,
    /** 다듬는 중(모임장). */
    EDITING,
    /** 게시 전 — 근무할 멤버에게는 "근무표를 만들고 있어요"만 보인다(대안·배정은 안 보임). */
    PREPARING,
    /** 게시됨. */
    PUBLISHED
}
