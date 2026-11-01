package com.jaeychoi.omnime.domain.schedule.team;

/**
 * 모임 일정의 성격. 모임 일정은 개인 종류가 없어 성격을 모임 곁 줄에 적는다({@code team_schedules.kind}, 재설계 PR-D). 값은 종류의 성격과
 * 같다 — 개인 일정은 주인 종류의 성격을, 모임 일정은 이것을 그 일정의 성격으로 쓴다({@code ScheduleMembers#ownerCategoryTypesOf}).
 */
public enum TeamCategoryType {
    /** 일정. */
    PLAIN,
    /** 할 일 — 완료는 함께(누가 체크하면 모두에게 완료), 하위 작업도 함께, 마감이 지나면 밀린다. */
    TODO,
    /** 챌린지 — 함께하는 챌린지처럼 사람마다 체크하고 모두 체크하면 그 회차가 완료다. */
    CHALLENGE,
    /** 기념일 — 요청·신청·답 없이 멤버 모두의 캘린더에 든다. */
    ANNIVERSARY,
    /** 여정 — 하루 종일이고 반복하지 않는다. 참여자는 코스를 고칠 수 있다. */
    ITINERARY;

    /** 기념일은 멤버 모두가 바로 참여자다 — 요청·신청을 쓰지 않는다. */
    public boolean includesWholeTeam() {
        return this == ANNIVERSARY;
    }
}
