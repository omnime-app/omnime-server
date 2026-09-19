package com.jaeychoi.omnime.domain.billing.notification;

/**
 * Apple 서버 알림의 서명을 검증하고 푼다. 인프라가 구현한다.
 *
 * <p>알림 주소는 로그인 없이 열려 있다 — 누구나 부를 수 있다. 서명이 Apple 것이 아니면
 * {@link com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException}을 던진다.
 */
public interface StoreNotificationVerifier {

    VerifiedNotification verifyNotification(String signedPayload);
}
