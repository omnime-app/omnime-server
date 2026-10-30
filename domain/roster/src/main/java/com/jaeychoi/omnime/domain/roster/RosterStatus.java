package com.jaeychoi.omnime.domain.roster;

/**
 * 근무표의 상태. 계산 중(SOLVING)은 근무표가 아니라 계산 한 번이 든다 — 계산이 실패해도 근무표가 어정쩡한 상태에 남지 않게.
 * 대안 고르기({@link #CHOOSING})는 풀이기가 붙을 때 쓴다 — 그 전에는 신청을 닫으면 바로 다듬기다.
 */
public enum RosterStatus {
    /** 만드는 중. 근무할 멤버·특정 날 인원을 고른다. */
    DRAFT,
    /** 신청 받는 중. */
    REQUESTING,
    /** 대안 고르기. */
    CHOOSING,
    /** 다듬기(초안) — 배정 칸을 고친다. 직접 배정은 만들기 다음이 바로 여기다. */
    EDITING,
    /** 게시됨. */
    PUBLISHED
}
