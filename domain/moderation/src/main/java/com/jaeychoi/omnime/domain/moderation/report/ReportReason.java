package com.jaeychoi.omnime.domain.moderation.report;

/** 신고 사유 — 앱의 신고 시트 다섯 줄. */
public enum ReportReason {
    /** 스팸·광고. */
    SPAM,
    /** 욕설·괴롭힘. */
    HARASSMENT,
    /** 음란하거나 불쾌한 내용. */
    SEXUAL_OR_OFFENSIVE,
    /** 사칭. */
    IMPERSONATION,
    OTHER
}
