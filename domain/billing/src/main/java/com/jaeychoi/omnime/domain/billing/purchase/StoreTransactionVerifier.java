package com.jaeychoi.omnime.domain.billing.purchase;

/**
 * 앱이 보낸 서명된 거래(JWS)를 Apple 인증서로 검증하고 푼다. 인프라가 구현한다.
 *
 * <p>검증에 실패하면 {@link StorePurchaseRejectedException}을 던진다 — <b>앱이 "샀다"고 말하는 것만으로는
 * 권한이 생기지 않는다.</b>
 */
public interface StoreTransactionVerifier {

    VerifiedTransaction verify(String signedTransaction);
}
