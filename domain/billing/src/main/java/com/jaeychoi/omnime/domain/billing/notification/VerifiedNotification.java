package com.jaeychoi.omnime.domain.billing.notification;

import java.time.Instant;

import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;
import com.jaeychoi.omnime.domain.billing.purchase.VerifiedTransaction;

/**
 * Apple 서버 알림 하나. 서명을 검증한 뒤에만 만든다.
 *
 * @param notificationId Apple이 알림마다 붙이는 ID. Apple은 응답을 못 받으면 같은 알림을 다시 보낸다 — 이것으로
 *     한 번만 처리한다
 * @param type 예: {@code DID_RENEW}, {@code REFUND}, {@code EXPIRED}
 * @param subtype 예: {@code GRACE_PERIOD}, {@code AUTO_RENEW_DISABLED}. 없을 수 있다
 * @param transaction 알림이 실은 거래. 없을 수 있다(예: 테스트 알림)
 * @param renewal 알림이 실은 갱신 정보. 구독이 아니면 없다
 */
public record VerifiedNotification(
        String notificationId,
        String type,
        String subtype,
        StoreEnvironment environment,
        Instant signedAt,
        VerifiedTransaction transaction,
        VerifiedRenewal renewal) {

    public String originalTransactionId() {
        if (transaction != null) {
            return transaction.originalTransactionId();
        }
        return renewal == null ? null : renewal.originalTransactionId();
    }
}
