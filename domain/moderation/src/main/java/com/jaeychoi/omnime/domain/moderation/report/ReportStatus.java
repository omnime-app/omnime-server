package com.jaeychoi.omnime.domain.moderation.report;

/** 신고의 상태. 처리하면 같은 대상의 기다리던 신고가 함께 닫힌다. */
public enum ReportStatus {
    PENDING,
    /** 조치함(사용자 정지·모임 숨김). */
    ACTIONED,
    /** 문제 없음으로 닫음. */
    DISMISSED
}
