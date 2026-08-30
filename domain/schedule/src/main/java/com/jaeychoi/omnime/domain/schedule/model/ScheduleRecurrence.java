package com.jaeychoi.omnime.domain.schedule.model;

/**
 * 일정의 반복 주기. 서버는 규칙만 저장하고 개별 회차로 펼치지 않는다 — 펼치는 일은 화면을 그리는
 * 클라이언트가 한다.
 */
public enum ScheduleRecurrence {
    NONE,
    DAILY,
    WEEKLY,
    MONTHLY,
    YEARLY
}
