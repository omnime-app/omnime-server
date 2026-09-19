package com.jaeychoi.omnime.domain.billing;

/** 이 사람이 왜 이 요금제인지. 관리 콘솔과 문의 대응이 본다. */
public enum PlanSource {
    /** 아무것도 사지 않았다. */
    DEFAULT,
    /** 유효한 구독이 있다. */
    SUBSCRIPTION,
    /** 관리자가 기한을 정해 주었다. */
    GRANT
}
