package com.jaeychoi.omnime.domain.schedule.timepoll.model;

/** 시간 투표의 상태(설계 2절). */
public enum TimePollStatus {
    /** 모으는 중 — 답할 수 있다. */
    OPEN,
    /** 마감 — 답은 고정이고 만든 사람이 정하기를 기다린다. */
    CLOSED,
    /** 정함 — 모임 일정을 만들었다. */
    DECIDED,
    /** 그만 모음 — 만든 사람이 그만뒀거나 모임·사람이 바뀌었다. */
    CANCELED,
    /** 닫힘 — 첫 후보 시작까지 정하지 않았다. */
    EXPIRED
}
