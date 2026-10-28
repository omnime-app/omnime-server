package com.jaeychoi.omnime.domain.support;

/** 운영 채널에 올라가는 건의 종류. */
public enum CaseKind {
    INQUIRY,
    /** 대상 하나에 건 하나 — 같은 대상의 기다리는 신고를 묶는다. */
    REPORT
}
