package com.jaeychoi.omnime.domain.roster.view;

/** 카드의 상태 — 모임장은 근무표 상태 그대로, 근무할 멤버는 게시 전을 하나로 본다. */
public enum RosterCardState {
    /** 만드는 중(모임장). */
    DRAFT,
    /** 신청 받는 중. */
    REQUESTING,
    /** 대안 고르기(모임장). */
    CHOOSING,
    /** 다듬는 중(모임장). */
    EDITING,
    /** 게시 전 — 근무할 멤버에게는 "근무표를 만들고 있어요"만 보인다(대안·배정은 안 보임). */
    PREPARING,
    /** 게시됨. */
    PUBLISHED
}
