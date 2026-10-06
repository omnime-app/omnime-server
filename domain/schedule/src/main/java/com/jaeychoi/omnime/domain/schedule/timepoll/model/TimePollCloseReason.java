package com.jaeychoi.omnime.domain.schedule.timepoll.model;

/** 왜 마감했나. */
public enum TimePollCloseReason {
    /** 물어본 사람이 모두 골랐다. */
    ALL_ANSWERED,
    /** 마감 시각이 지났다. */
    DEADLINE,
    /** 만든 사람이 지금 마감했다. */
    EARLY
}
