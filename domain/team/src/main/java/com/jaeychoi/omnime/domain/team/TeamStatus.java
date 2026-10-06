package com.jaeychoi.omnime.domain.team;

/**
 * 모임의 상태.
 *
 * <pre>
 * ACTIVE ──끝나는 날·보관──▶ ARCHIVED ──모임장 삭제──▶ PENDING_DELETE ──7일──▶ (완전 삭제)
 * ACTIVE ──모임장 삭제 / 끝나는 날·삭제 / 혼자 남은 모임장 나가기──▶ PENDING_DELETE
 * PENDING_DELETE ──모임장 되살리기(7일 안)──▶ 직전 상태(ACTIVE 또는 ARCHIVED)
 * </pre>
 */
public enum TeamStatus {
    /** 진행 중. 들어오고 신청할 수 있는 유일한 상태다. */
    ACTIVE,
    /** 끝남 — 보기만 한다. 내 모임 수에는 든다. */
    ARCHIVED,
    /** 삭제 대기. 모임장에게만 보이고 내 모임 수에 들지 않는다. 7일 안에 되살릴 수 있다. */
    PENDING_DELETE
}
