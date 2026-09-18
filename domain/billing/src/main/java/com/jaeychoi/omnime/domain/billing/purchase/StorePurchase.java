package com.jaeychoi.omnime.domain.billing.purchase;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 받아 둔 거래 하나. 누구의 것이고 무엇을 켜는지까지 붙인 것이다.
 *
 * <p>구독은 갱신마다 거래가 하나씩 늘어난다 — 행 하나가 "구독"이 아니라 "결제 한 번"이다. 구독이 지금
 * 유효한지는 같은 {@code originalTransactionId}의 거래들을 보고 정한다({@link RefundPolicy}).
 */
public record StorePurchase(
        UUID id,
        UUID userId,
        String transactionId,
        String originalTransactionId,
        String productId,
        Entitlement entitlement,
        StoreEnvironment environment,
        Instant purchasedAt,
        Instant expiresAt,
        Instant revokedAt,
        boolean freeTrial,
        Instant signedAt,
        Instant recordedAt) {

    public static StorePurchase record(
            UUID userId, VerifiedTransaction transaction, Entitlement entitlement, Instant now) {
        return new StorePurchase(
                UuidV7.generate(),
                userId,
                transaction.transactionId(),
                transaction.originalTransactionId(),
                transaction.productId(),
                entitlement,
                transaction.environment(),
                transaction.purchasedAt(),
                transaction.expiresAt(),
                transaction.revokedAt(),
                transaction.freeTrial(),
                transaction.signedAt(),
                now);
    }

    /**
     * 같은 거래가 다시 왔을 때. Apple이 나중에 거둔(환불) 사실처럼 <b>바뀔 수 있는 것만</b> 새 값으로 바꾼다.
     * 누구의 것인지와 무엇을 켜는지는 처음 받은 그대로다.
     *
     * <p><b>더 옛날에 서명된 소식이면 바꾸지 않는다.</b> Apple 알림은 순서를 보장하지 않는다 — 환불 취소가
     * 먼저 오고 환불이 뒤늦게 오면, 늦게 온 옛 소식이 지금 상태를 덮는다.
     */
    public StorePurchase refreshedBy(VerifiedTransaction transaction) {
        if (signedAt != null
                && transaction.signedAt() != null
                && transaction.signedAt().isBefore(signedAt)) {
            return this;
        }
        return new StorePurchase(
                id,
                userId,
                transactionId,
                originalTransactionId,
                productId,
                entitlement,
                environment,
                purchasedAt,
                transaction.expiresAt(),
                transaction.revokedAt(),
                freeTrial,
                transaction.signedAt(),
                recordedAt);
    }

    /** 지금 이 거래가 권한을 켜고 있는지. */
    public boolean grantsAccessAt(Instant now, RefundPolicy refundPolicy) {
        if (revokedAt != null) {
            return refundPolicy.keepsAccessAfterRevocation(this, now);
        }
        return expiresAt == null || now.isBefore(expiresAt);
    }
}
