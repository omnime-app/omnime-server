package com.jaeychoi.omnime.domain.schedule.timepoll.model;

/** 물어본 사람 한 명의 답 상태. */
public enum TimePollAnswer {
    /** 아직 고르지 않았다. */
    PENDING,
    /** 칸을 칠했다. */
    AVAILABLE,
    /** "되는 때가 없어요" — 고른 것으로 센다. */
    NONE
}
