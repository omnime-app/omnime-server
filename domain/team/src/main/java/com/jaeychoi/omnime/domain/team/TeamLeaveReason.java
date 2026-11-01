package com.jaeychoi.omnime.domain.team;

/**
 * 멤버 줄이 빠진 까닭(재설계 PR-D, 설계 6절). 줄은 지우지 않고 빠진 때와 이 까닭을 적는다 — 다시 들어오면 그 줄을 되살린다.
 */
public enum TeamLeaveReason {
    /** 스스로 나갔다. */
    LEFT,
    /** 모임장이 내보냈다. */
    KICKED,
    /** 차단하면서 나가거나 내보냈다(차단 시트 M1·M2). */
    BLOCKED,
    /** 삭제 대기에서 되살릴 때 모임 수가 한도라 돌아오지 못했다. */
    RESTORE_LIMIT
}
