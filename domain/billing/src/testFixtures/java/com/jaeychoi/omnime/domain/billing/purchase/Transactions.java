package com.jaeychoi.omnime.domain.billing.purchase;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** 검증을 마친 거래의 픽스처. 기본값을 들고, 테스트는 신경 쓰는 것만 바꾼다. */
public final class Transactions {

    public static final String MONTHLY = "app.omnime.plus.monthly";
    public static final String AD_FREE = "app.omnime.adfree";

    private Transactions() {}

    /** {@code buyer}가 {@code at}에 산 월간 구독의 첫 결제. 한 달 뒤 끝난다. */
    public static VerifiedTransaction monthly(UUID buyer, String transactionId, Instant at) {
        return new VerifiedTransaction(
                transactionId,
                "original-" + transactionId,
                MONTHLY,
                buyer,
                false,
                StoreEnvironment.PRODUCTION,
                at,
                at.plus(Duration.ofDays(30)),
                null,
                false,
                at);
    }

    public static VerifiedTransaction adFree(UUID buyer, String transactionId, Instant at) {
        return new VerifiedTransaction(
                transactionId,
                transactionId,
                AD_FREE,
                buyer,
                false,
                StoreEnvironment.PRODUCTION,
                at,
                null,
                null,
                false,
                at);
    }

    public static VerifiedTransaction revoked(VerifiedTransaction transaction, Instant at) {
        return new VerifiedTransaction(
                transaction.transactionId(),
                transaction.originalTransactionId(),
                transaction.productId(),
                transaction.appAccountToken(),
                transaction.familyShared(),
                transaction.environment(),
                transaction.purchasedAt(),
                transaction.expiresAt(),
                at,
                transaction.freeTrial(),
                at);
    }

    public static VerifiedTransaction familyShared(VerifiedTransaction transaction) {
        return new VerifiedTransaction(
                transaction.transactionId(),
                transaction.originalTransactionId(),
                transaction.productId(),
                transaction.appAccountToken(),
                true,
                transaction.environment(),
                transaction.purchasedAt(),
                transaction.expiresAt(),
                transaction.revokedAt(),
                transaction.freeTrial(),
                transaction.signedAt());
    }

    public static VerifiedTransaction withoutAccountToken(VerifiedTransaction transaction) {
        return new VerifiedTransaction(
                transaction.transactionId(),
                transaction.originalTransactionId(),
                transaction.productId(),
                null,
                transaction.familyShared(),
                transaction.environment(),
                transaction.purchasedAt(),
                transaction.expiresAt(),
                transaction.revokedAt(),
                transaction.freeTrial(),
                transaction.signedAt());
    }
}
