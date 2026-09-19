package com.jaeychoi.omnime.domain.billing.purchase;

import java.time.Instant;

/**
 * Apple이 거둔(환불된) 거래를 어떻게 다룰지.
 *
 * <p><b>해지는 여기 오지 않는다.</b> 자동 갱신을 끄는 것은 거래를 거두지 않으므로 결제한 기간이 끝날
 * 때까지 그대로 유효하다. 여기는 돈을 돌려받은 경우다.
 */
public enum RefundPolicy {
    /** 거둔 순간 권한도 거둔다. Apple 쪽 상태(앱의 권한 목록)와 같다. */
    REVOKE_IMMEDIATELY,
    /**
     * 구독은 결제한 기간이 끝날 때까지 둔다. 1회 구매(광고 제거)는 끝나는 때가 없으므로 거둔다 — 그대로 두면
     * 돈을 돌려받고도 영구히 쓴다.
     */
    KEEP_UNTIL_PERIOD_ENDS;

    boolean keepsAccessAfterRevocation(StorePurchase purchase, Instant now) {
        return this == KEEP_UNTIL_PERIOD_ENDS && purchase.expiresAt() != null && now.isBefore(purchase.expiresAt());
    }
}
