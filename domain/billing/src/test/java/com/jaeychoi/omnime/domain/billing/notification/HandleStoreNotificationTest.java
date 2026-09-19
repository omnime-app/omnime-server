package com.jaeychoi.omnime.domain.billing.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.billing.notification.HandleStoreNotification.Outcome;
import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;
import com.jaeychoi.omnime.domain.billing.purchase.InMemoryStorePurchases;
import com.jaeychoi.omnime.domain.billing.purchase.ProductCatalog;
import com.jaeychoi.omnime.domain.billing.purchase.RecordStorePurchase;
import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;
import com.jaeychoi.omnime.domain.billing.purchase.Transactions;
import com.jaeychoi.omnime.domain.billing.purchase.VerifiedTransaction;

class HandleStoreNotificationTest {

    private static final Instant BOUGHT = Instant.parse("2026-09-01T00:00:00Z");
    private static final UUID BUYER = UUID.randomUUID();

    private final InMemoryStorePurchases purchases = new InMemoryStorePurchases();
    private final InMemorySubscriptionStates subscriptions = new InMemorySubscriptionStates();
    private final InMemoryStoreNotificationLog log = new InMemoryStoreNotificationLog();
    private final Clock clock = Clock.fixed(BOUGHT, ZoneOffset.UTC);
    private final RecordStorePurchase record = new RecordStorePurchase(
            signed -> {
                throw new UnsupportedOperationException("알림 경로는 이미 검증된 거래를 넘긴다");
            },
            new ProductCatalog(Map.of(Transactions.MONTHLY, Entitlement.PLUS)),
            purchases,
            clock);

    private Outcome handle(VerifiedNotification notification) {
        return new HandleStoreNotification(signed -> notification, log, record, purchases, subscriptions, clock)
                .handle("signed-payload");
    }

    private static VerifiedNotification notification(
            String id, String type, VerifiedTransaction transaction, VerifiedRenewal renewal) {
        return new VerifiedNotification(
                id,
                type,
                null,
                StoreEnvironment.PRODUCTION,
                transaction == null ? BOUGHT : transaction.signedAt(),
                transaction,
                renewal);
    }

    /** 앱이 꺼져 있어도 갱신은 알림으로 온다. 새 거래가 생기고, 주인은 거래에 실린 사용자 ID다. */
    @Test
    void recordsARenewalForTheBuyerEvenWithoutTheApp() {
        VerifiedTransaction renewal = Transactions.monthly(BUYER, "t-2", BOUGHT.plus(Duration.ofDays(30)));

        Outcome outcome = handle(notification("n-1", "DID_RENEW", renewal, null));

        assertThat(outcome).isEqualTo(Outcome.APPLIED);
        assertThat(purchases.findByTransactionId("t-2"))
                .get()
                .extracting(p -> p.userId())
                .isEqualTo(BUYER);
        assertThat(log.get("n-1").userId()).isEqualTo(BUYER);
        assertThat(log.get("n-1").outcome()).isEqualTo("APPLIED");
    }

    /** Apple은 200을 받지 못하면 다시 보낸다. 같은 알림은 한 번만 처리한다. */
    @Test
    void handlesTheSameNotificationOnlyOnce() {
        VerifiedNotification renewal =
                notification("n-1", "DID_RENEW", Transactions.monthly(BUYER, "t-2", BOUGHT), null);

        handle(renewal);
        Outcome again = handle(renewal);

        assertThat(again).isEqualTo(Outcome.DUPLICATE);
        assertThat(log.count()).isEqualTo(1);
    }

    @Test
    void takesARefundOntoTheTransactionAlreadyRecorded() {
        VerifiedTransaction bought = Transactions.monthly(BUYER, "t-1", BOUGHT);
        handle(notification("n-1", "SUBSCRIBED", bought, null));

        handle(notification("n-2", "REFUND", Transactions.revoked(bought, BOUGHT.plus(Duration.ofDays(2))), null));

        assertThat(purchases.findByTransactionId("t-1").orElseThrow().revokedAt())
                .isEqualTo(BOUGHT.plus(Duration.ofDays(2)));
    }

    /** 앱이 사용자 ID를 싣지 않은 거래라도, 이미 받아 둔 같은 구독의 주인에게 붙는다. */
    @Test
    void findsTheOwnerFromTheSubscriptionAlreadyRecorded() {
        VerifiedTransaction first = Transactions.monthly(BUYER, "t-1", BOUGHT);
        handle(notification("n-1", "SUBSCRIBED", first, null));
        VerifiedTransaction renewal = new VerifiedTransaction(
                "t-2",
                first.originalTransactionId(),
                first.productId(),
                null,
                false,
                StoreEnvironment.PRODUCTION,
                first.expiresAt(),
                first.expiresAt().plus(Duration.ofDays(30)),
                null,
                false,
                first.expiresAt());

        assertThat(handle(notification("n-2", "DID_RENEW", renewal, null))).isEqualTo(Outcome.APPLIED);
        assertThat(purchases.findByTransactionId("t-2").orElseThrow().userId()).isEqualTo(BUYER);
    }

    /** 앱이 거래를 보내기 전에 알림이 먼저 오면 누구의 것인지 모른다. 기록만 남긴다 — 앱이 보내면 반영된다. */
    @Test
    void keepsOnlyARecordWhenTheOwnerIsNotKnownYet() {
        VerifiedTransaction anonymous = Transactions.withoutAccountToken(Transactions.monthly(BUYER, "t-1", BOUGHT));

        assertThat(handle(notification("n-1", "SUBSCRIBED", anonymous, null))).isEqualTo(Outcome.UNOWNED);
        assertThat(purchases.count()).isZero();
        assertThat(log.get("n-1").outcome()).isEqualTo("UNOWNED");
    }

    @Test
    void remembersTheGracePeriodAndTheRenewalSwitch() {
        VerifiedTransaction bought = Transactions.monthly(BUYER, "t-1", BOUGHT);
        Instant graceEnds = bought.expiresAt().plus(Duration.ofDays(16));

        handle(notification(
                "n-1",
                "DID_FAIL_TO_RENEW",
                bought,
                new VerifiedRenewal(bought.originalTransactionId(), BUYER, true, graceEnds)));

        SubscriptionState state =
                subscriptions.find(bought.originalTransactionId()).orElseThrow();
        assertThat(state.gracePeriodExpiresAt()).isEqualTo(graceEnds);
        assertThat(state.userId()).isEqualTo(BUYER);
    }

    @Test
    void answersAppleButKeepsNothingFromAFamilySharedPurchase() {
        VerifiedTransaction shared = Transactions.familyShared(Transactions.monthly(BUYER, "t-1", BOUGHT));

        assertThat(handle(notification("n-1", "SUBSCRIBED", shared, null))).isEqualTo(Outcome.REJECTED);
        assertThat(purchases.count()).isZero();
    }
}
