package com.jaeychoi.omnime.domain.schedule.deletion;

/** 되살리기의 결과. */
public enum RestoreOutcome {
    /** 되살렸다(이미 살아 있었던 것도). */
    RESTORED,
    /** 그 사람이 되살릴 수 있게 지운 일정이 없다 — 없는 것과 남의 것을 가르지 않는다. */
    NOT_FOUND,
    /**
     * 모임 일정인데 돌아갈 모임이 없다 — 모임이 끝났거나(끝남·삭제 대기·운영자 숨김) 일정 주인이 그 모임을 나갔다. 되살리면 멤버가 아닌
     * 사람의 모임 일정이 되거나 끝난 모임에 일정이 생긴다.
     */
    TEAM_UNAVAILABLE,
    /**
     * 개인 근무인데 그날 같은 시간대 근무가 이미 다시 있다 — 되살리면 같은 날 같은 시간대가 둘이 된다(부분 유니크 인덱스가 막는다).
     */
    SHIFT_TAKEN
}
