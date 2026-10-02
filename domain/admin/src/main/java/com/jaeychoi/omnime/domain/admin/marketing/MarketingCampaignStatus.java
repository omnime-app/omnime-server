package com.jaeychoi.omnime.domain.admin.marketing;

public enum MarketingCampaignStatus {
    /** 받는 사람 가운데 아직 보내지 않은 사람이 남아 있다. */
    SENDING,
    /** 모두에게 한 번씩 시도했다. */
    DONE,
    /** 모두에게 시도했는데 한 사람에게도 닿지 않았다 — 실패만 있고 도착이 없다. 제공자 장애나 자격 증명 문제다. */
    FAILED
}
