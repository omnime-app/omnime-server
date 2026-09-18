package com.jaeychoi.omnime.domain.billing.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException.Reason;

class RecordStorePurchaseTest {

    private static final Instant NOW = Instant.parse("2026-09-19T00:00:00Z");
    private static final UUID BUYER = UUID.randomUUID();
    private static final UUID SOMEONE_ELSE = UUID.randomUUID();

    private final InMemoryStorePurchases purchases = new InMemoryStorePurchases();
    private final ProductCatalog products = new ProductCatalog(
            Map.of(Transactions.MONTHLY, Entitlement.PLUS, Transactions.AD_FREE, Entitlement.AD_FREE));

    /** 서명을 푼 결과를 그대로 돌려주는 검증기. 서명 검증 자체는 인프라 테스트가 맡는다. */
    private RecordStorePurchase recordingWith(VerifiedTransaction transaction) {
        return new RecordStorePurchase(signed -> transaction, products, purchases, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void recordsTheBuyersSubscriptionAndWhatItTurnsOn() {
        StorePurchase recorded =
                recordingWith(Transactions.monthly(BUYER, "t-1", NOW)).record(BUYER, "jws");

        assertThat(recorded.userId()).isEqualTo(BUYER);
        assertThat(recorded.entitlement()).isEqualTo(Entitlement.PLUS);
        assertThat(recorded.expiresAt()).isEqualTo(NOW.plusSeconds(30L * 24 * 3600));
        assertThat(purchases.count()).isEqualTo(1);
    }

    /** 앱이 다시 보내고, 복원이 보내고, 알림도 싣는다. 몇 번이 와도 한 번만 반영된다. */
    @Test
    void takesTheSameTransactionOnlyOnceHoweverOftenItArrives() {
        RecordStorePurchase record = recordingWith(Transactions.monthly(BUYER, "t-1", NOW));

        StorePurchase first = record.record(BUYER, "jws");
        StorePurchase again = record.record(BUYER, "jws");

        assertThat(purchases.count()).isEqualTo(1);
        assertThat(again.id()).isEqualTo(first.id());
    }

    /** 환불로 거둔 사실은 나중에 같은 거래에 실려 온다. 그때 바뀌는 것은 그것뿐이다. */
    @Test
    void takesALaterRevocationOfTheSameTransaction() {
        VerifiedTransaction bought = Transactions.monthly(BUYER, "t-1", NOW);
        recordingWith(bought).record(BUYER, "jws");

        StorePurchase refreshed = recordingWith(Transactions.revoked(bought, NOW.plusSeconds(3600)))
                .record(BUYER, "jws");

        assertThat(refreshed.revokedAt()).isEqualTo(NOW.plusSeconds(3600));
        assertThat(refreshed.userId()).isEqualTo(BUYER);
        assertThat(purchases.count()).isEqualTo(1);
    }

    /** 알림은 순서를 보장하지 않는다. 환불 취소(새 소식) 뒤에 환불(옛 소식)이 늦게 와도 지금 상태를 덮지 않는다. */
    @Test
    void ignoresAnOlderNewsOfTheSameTransaction() {
        VerifiedTransaction bought = Transactions.monthly(BUYER, "t-1", NOW);
        VerifiedTransaction refunded = Transactions.revoked(bought, NOW.plusSeconds(3600));
        recordingWith(bought).record(BUYER, "jws");
        VerifiedTransaction reversedLater = new VerifiedTransaction(
                bought.transactionId(),
                bought.originalTransactionId(),
                bought.productId(),
                bought.appAccountToken(),
                false,
                bought.environment(),
                bought.purchasedAt(),
                bought.expiresAt(),
                null,
                false,
                NOW.plusSeconds(7200));
        recordingWith(reversedLater).record(BUYER, "jws");

        StorePurchase afterLateRefund = recordingWith(refunded).record(BUYER, "jws");

        assertThat(afterLateRefund.revokedAt()).as("늦게 온 옛 환불 소식은 무시한다").isNull();
    }

    @Test
    void refusesFamilySharing() {
        RecordStorePurchase record = recordingWith(Transactions.familyShared(Transactions.monthly(BUYER, "t-1", NOW)));

        assertThatThrownBy(() -> record.record(BUYER, "jws"))
                .isInstanceOf(StorePurchaseRejectedException.class)
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.FAMILY_SHARED);
        assertThat(purchases.count()).isZero();
    }

    @Test
    void refusesAProductWeDoNotSell() {
        RecordStorePurchase record = new RecordStorePurchase(
                signed -> Transactions.monthly(BUYER, "t-1", NOW),
                new ProductCatalog(Map.of()),
                purchases,
                Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> record.record(BUYER, "jws"))
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.UNKNOWN_PRODUCT);
    }

    /** 앱은 산 사람의 ID를 거래에 싣는다. 다른 계정으로 로그인한 채 보내면 받지 않는다. */
    @Test
    void refusesATransactionTheAppBoundToAnotherAccount() {
        RecordStorePurchase record = recordingWith(Transactions.monthly(BUYER, "t-1", NOW));

        assertThatThrownBy(() -> record.record(SOMEONE_ELSE, "jws"))
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.OTHER_ACCOUNT);
    }

    /** 앱이 ID를 싣지 않은 거래라도, 이미 다른 사람이 가진 구독이면 옮기지 않는다. */
    @Test
    void doesNotMoveASubscriptionToAnotherAccountOnRestore() {
        VerifiedTransaction bought = Transactions.withoutAccountToken(Transactions.monthly(BUYER, "t-1", NOW));
        recordingWith(bought).record(BUYER, "jws");

        assertThatThrownBy(() -> recordingWith(bought).record(SOMEONE_ELSE, "jws"))
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.OTHER_ACCOUNT);
    }
}
