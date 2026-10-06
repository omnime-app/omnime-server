package com.jaeychoi.omnime.domain.schedule.team.list;

/**
 * 모임 화면 일정 칸의 갈래. 판정은 일정 검색의 예정·지난과 같다 — 반복 계열은 반복 끝으로, 아니면 끝(없으면 시작)으로 본다.
 */
public enum TeamScheduleScope {
    /** 아직 끝나지 않은 일정, 시작이 이른 차례. */
    UPCOMING,
    /** 끝난 일정, 시작이 늦은 차례. */
    PAST
}
