package com.jaeychoi.omnime.domain.billing.purchase;

/**
 * 상품을 사면 켜지는 것. 상품 ID가 무엇이든(월간·연간) 켜지는 것은 이 둘뿐이다.
 *
 * <p>구독과 광고 제거를 한 값으로 묶지 않는다 — 광고 제거만 산 사람은 Plus가 아니고, Plus가 끝나도 광고
 * 제거는 남는다.
 */
public enum Entitlement {
    /** Plus 요금제. 자동 갱신 구독이 켠다. */
    PLUS,
    /** 광고 없음. 1회 구매가 영구히 켠다. */
    AD_FREE
}
