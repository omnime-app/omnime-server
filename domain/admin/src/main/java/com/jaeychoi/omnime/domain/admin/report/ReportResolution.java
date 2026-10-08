package com.jaeychoi.omnime.domain.admin.report;

/** 신고 처리 — 사용자 정지, 모임 숨김, 문제 없음(닫기). */
public enum ReportResolution {
    SUSPEND_USER,
    HIDE_TEAM,
    NONE;

    /** 닫힌 신고의 상태 — 조치했으면 {@code ACTIONED}, 문제 없음이면 {@code DISMISSED}. */
    public String closedStatus() {
        return this == NONE ? "DISMISSED" : "ACTIONED";
    }
}
