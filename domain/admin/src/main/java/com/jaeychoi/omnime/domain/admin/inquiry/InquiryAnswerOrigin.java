package com.jaeychoi.omnime.domain.admin.inquiry;

/** 문의 답이 어디서 왔나. 자동 답만 관리자가 없다 — 사람이 누르지 않았다. */
public enum InquiryAnswerOrigin {
    /** 관리 콘솔. */
    CONSOLE,
    /** 운영 채널의 버튼. */
    OPS,
    /** 분류 에이전트가 허락된 종류에 바로 답했다. */
    AUTO
}
