package com.jaeychoi.omnime.domain.admin.marketing;

/** 받는 사람 한 명에게 보낸 결과. */
public enum MarketingDeliveryOutcome {
    /** APNs가 한 대 이상의 기기에서 받았다. 사용자가 봤는지는 아니다. */
    DELIVERED,
    /** 보내려 했지만 어느 기기도 받지 않았다. */
    FAILED,
    /** 보내지 않았다 — 그 사이 동의를 껐거나, 탈퇴했거나, 그 사람의 시간대가 야간이 됐다. */
    SKIPPED
}
