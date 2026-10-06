package com.jaeychoi.omnime.domain.schedule.timepoll.model;

/** 후보 날짜를 어떻게 골랐나. */
public enum TimePollDateMode {
    /** 날짜 선택 — 띄엄띄엄 고른 날(1~28일). */
    DATES,
    /** 기간 선택 — 첫날부터 끝날까지(28일 이하). */
    RANGE
}
