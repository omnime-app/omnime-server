package com.jaeychoi.omnime.domain.schedule.deletion;

/** 일정이 어떻게 지워졌나. 지운 행의 {@code deleted_via}에 이름 그대로 적는다. */
public enum ScheduleDeletedVia {
    /** 앱의 삭제(소유자). */
    APP,
    /** 취소 제안을 반영했다(수동 수락·자동 반영·Omni 카드). */
    PROPOSAL,
    /** 외부 캘린더 동기화가 원본을 따라 지웠다(가져온 일정·기기 짝 끄기). */
    SYNC,
    /** 모임을 나가며 넘길 사람이 없어 지웠다. */
    TEAM;

    /** 사람이 지운 것이라 되살릴 수 있나. 동기화가 지운 것은 원본이 다시 가져오고, 모임에서 지운 것은 이미 나간 모임의 일정이다. */
    public boolean restorable() {
        return this == APP || this == PROPOSAL;
    }
}
