package com.jaeychoi.omnime.domain.schedule.timepoll.model;

/** 왜 마감했나. 다른 날짜로 다시 물어 닫힌 투표({@link #REPLACED})는 그만 모은 투표(CANCELED)에만 있다. */
public enum TimePollCloseReason {
    /** 물어본 사람이 모두 골랐다. */
    ALL_ANSWERED,
    /** 마감 시각이 지났다. */
    DEADLINE,
    /** 만든 사람이 지금 마감했다. */
    EARLY,
    /** 만든 사람이 다른 날짜로 다시 물어 새 투표로 갈음했다 — 알림 없이 그만 모은다(CANCELED). */
    REPLACED
}
