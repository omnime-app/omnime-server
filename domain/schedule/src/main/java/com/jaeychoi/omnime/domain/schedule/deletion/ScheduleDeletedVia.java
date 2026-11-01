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
    TEAM,
    /**
     * 모임을 완전히 지웠다(삭제 대기가 끝난 정리). 모임은 지움 표시로 남고 일정의 모임 곁 줄({@code team_schedules})이 그 모임을 계속 가리킨다(재설계 PR-D) —
     * 개인 일정처럼 보일 수 있어 어떤 길로도 되살리지 않는다.
     */
    TEAM_DELETED,
    /** 근무표가 지웠다 — 다시 게시해 빠진 근무, 근무표 지우기. 근무는 근무표가 가진 것이라 되살리지 않는다. */
    ROSTER;

    /**
     * 사람이 지운 것이라 되살릴 수 있나. 동기화가 지운 것은 원본이 다시 가져오고, 모임에서 지운 것은 이미 나간(또는 없어진) 모임의
     * 일정이다. 앱·제안으로 지웠어도 그 뒤 모임이 완전히 지워졌으면 되살리지 않는다(저장소가 지운 모임으로 거른다).
     */
    public boolean restorable() {
        return this == APP || this == PROPOSAL;
    }
}
