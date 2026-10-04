package com.jaeychoi.omnime.domain.schedule.team;

/** 모임 일정 응답의 갈래. */
public enum TeamRequestKind {
    /** 참여 요청 — 만든 사람이 팀원에게. 만든 때 대상이 정해진다. */
    INVITE,
    /** 참여 신청 — 팀원이 만든 사람에게. */
    APPLY,
    /** 다시 묻기 — 날짜·시간이 바뀌어 참여자에게 다시 묻는다. 반복 일정이면 계열 전체 또는 한 회차다. */
    RECONFIRM
}
