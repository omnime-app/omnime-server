package com.jaeychoi.omnime.domain.support;

/** 분류 결과. 모르는 값은 {@link #UNKNOWN}으로 읽는다 — 모델이 지어낸 이름이 다른 종류로 새지 않게. */
public enum CaseTopic {
    /** 앱 쓰는 법. */
    HOW_TO,
    /** 내 상태(남은 횟수·연동 상태 등). */
    MY_STATUS,
    BUG,
    SUGGESTION,
    COMPLAINT,
    PAYMENT,
    ACCOUNT,
    /** 내 개인정보 열람·삭제 같은 요청. */
    PRIVACY,
    /** 다른 회원의 정보를 달라는 요청. 어떤 경우에도 정해진 말로만 답한다. */
    OTHERS_DATA,
    /** 신고. */
    REPORT,
    UNKNOWN;

    public static CaseTopic parse(String value) {
        if (value == null) {
            return UNKNOWN;
        }
        for (CaseTopic topic : values()) {
            if (topic.name().equalsIgnoreCase(value.strip())) {
                return topic;
            }
        }
        return UNKNOWN;
    }
}
