package com.jaeychoi.omnime.infrastructure.appstore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.apple.itunes.storekit.model.Environment;
import com.apple.itunes.storekit.verification.SignedDataVerifier;
import com.jaeychoi.omnime.domain.billing.notification.VerifiedNotification;
import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException.Reason;
import com.jaeychoi.omnime.domain.billing.purchase.VerifiedTransaction;

class AppStoreVerifierTest {

    private static final String BUNDLE_ID = "com.jaeychoi.omnime";
    private static final long APP_APPLE_ID = 1234567890L;
    private static final Instant PURCHASED = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant EXPIRES = Instant.parse("2026-10-01T00:00:00Z");
    private static final UUID BUYER = UUID.randomUUID();

    private final FakeAppleChain chain = new FakeAppleChain();

    private SignedDataVerifier verifierFor(Environment environment, Long appAppleId) {
        return new SignedDataVerifier(Set.of(chain.rootCertificate()), BUNDLE_ID, appAppleId, environment, false);
    }

    private AppStoreVerifier sandboxOnly() {
        return new AppStoreVerifier(null, verifierFor(Environment.SANDBOX, null));
    }

    private AppStoreVerifier productionAndSandbox() {
        return new AppStoreVerifier(
                verifierFor(Environment.PRODUCTION, APP_APPLE_ID), verifierFor(Environment.SANDBOX, null));
    }

    private Map<String, Object> transaction(String environment) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("bundleId", BUNDLE_ID);
        payload.put("environment", environment);
        payload.put("transactionId", "2000000123");
        payload.put("originalTransactionId", "2000000100");
        payload.put("productId", "app.omnime.plus.monthly");
        payload.put("type", "Auto-Renewable Subscription");
        payload.put("inAppOwnershipType", "PURCHASED");
        payload.put("purchaseDate", PURCHASED.toEpochMilli());
        payload.put("expiresDate", EXPIRES.toEpochMilli());
        payload.put("signedDate", PURCHASED.toEpochMilli());
        payload.put("appAccountToken", BUYER.toString());
        payload.put("offerDiscountType", "FREE_TRIAL");
        return payload;
    }

    @Test
    void readsWhatAppleSignedIntoATestFlightTransaction() {
        VerifiedTransaction verified = sandboxOnly().verify(chain.sign(transaction("Sandbox")));

        assertThat(verified.transactionId()).isEqualTo("2000000123");
        assertThat(verified.originalTransactionId()).isEqualTo("2000000100");
        assertThat(verified.productId()).isEqualTo("app.omnime.plus.monthly");
        assertThat(verified.appAccountToken()).isEqualTo(BUYER);
        assertThat(verified.environment()).isEqualTo(StoreEnvironment.SANDBOX);
        assertThat(verified.purchasedAt()).isEqualTo(PURCHASED);
        assertThat(verified.expiresAt()).isEqualTo(EXPIRES);
        assertThat(verified.revokedAt()).isNull();
        assertThat(verified.familyShared()).isFalse();
        assertThat(verified.freeTrial()).isTrue();
    }

    /** 운영 서버로 온 TestFlight 거래. 운영 검증기가 "환경이 다르다"고 돌려보내면 샌드박스로 다시 본다. */
    @Test
    void fallsBackToSandboxOnlyWhenTheEnvironmentDiffers() {
        AppStoreVerifier verifier = productionAndSandbox();

        assertThat(verifier.verify(chain.sign(transaction("Production"))).environment())
                .isEqualTo(StoreEnvironment.PRODUCTION);
        assertThat(verifier.verify(chain.sign(transaction("Sandbox"))).environment())
                .isEqualTo(StoreEnvironment.SANDBOX);
    }

    @Test
    void marksFamilySharing() {
        Map<String, Object> payload = transaction("Sandbox");
        payload.put("inAppOwnershipType", "FAMILY_SHARED");

        assertThat(sandboxOnly().verify(chain.sign(payload)).familyShared()).isTrue();
    }

    @Test
    void refusesASignatureThatDoesNotMatchTheCertificate() {
        assertThatThrownBy(() -> sandboxOnly().verify(chain.signWithAnotherKey(transaction("Sandbox"))))
                .isInstanceOf(StorePurchaseRejectedException.class)
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.INVALID_TRANSACTION);
    }

    /** 다른 앱의 진짜 거래를 우리 것이라고 내밀어도 받지 않는다. */
    @Test
    void refusesAnotherAppsTransaction() {
        Map<String, Object> payload = transaction("Sandbox");
        payload.put("bundleId", "com.someone.else");

        assertThatThrownBy(() -> sandboxOnly().verify(chain.sign(payload)))
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.INVALID_TRANSACTION);
    }

    /** 앱 번호가 아직 없어 운영 검증기가 없으면 운영 거래는 받지 않는다. */
    @Test
    void refusesAProductionTransactionUntilTheAppIdIsConfigured() {
        assertThatThrownBy(() -> sandboxOnly().verify(chain.sign(transaction("Production"))))
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.INVALID_TRANSACTION);
    }

    @Test
    void refusesSomethingThatIsNotAJwsAtAll() {
        assertThatThrownBy(() -> sandboxOnly().verify("not-a-transaction"))
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.INVALID_TRANSACTION);
    }

    /** 알림 안의 거래·갱신 정보도 서명돼 있다. 알림을 푼 환경의 검증기로 함께 푼다. */
    @Test
    void readsANotificationWithTheTransactionAndRenewalInside() {
        Map<String, Object> renewal = new HashMap<>();
        renewal.put("originalTransactionId", "2000000100");
        renewal.put("autoRenewStatus", 1);
        renewal.put(
                "gracePeriodExpiresDate", EXPIRES.plusSeconds(16L * 24 * 3600).toEpochMilli());
        renewal.put("appAccountToken", BUYER.toString());
        renewal.put("environment", "Sandbox");
        renewal.put("signedDate", PURCHASED.toEpochMilli());

        Map<String, Object> data = new HashMap<>();
        data.put("environment", "Sandbox");
        data.put("bundleId", BUNDLE_ID);
        data.put("signedTransactionInfo", chain.sign(transaction("Sandbox")));
        data.put("signedRenewalInfo", chain.sign(renewal));

        Map<String, Object> notification = new HashMap<>();
        notification.put("notificationType", "DID_FAIL_TO_RENEW");
        notification.put("subtype", "GRACE_PERIOD");
        notification.put("notificationUUID", "0b9a-notification");
        notification.put("version", "2.0");
        notification.put("signedDate", PURCHASED.toEpochMilli());
        notification.put("data", data);

        VerifiedNotification verified = productionAndSandbox().verifyNotification(chain.sign(notification));

        assertThat(verified.notificationId()).isEqualTo("0b9a-notification");
        assertThat(verified.type()).isEqualTo("DID_FAIL_TO_RENEW");
        assertThat(verified.subtype()).isEqualTo("GRACE_PERIOD");
        assertThat(verified.environment()).isEqualTo(StoreEnvironment.SANDBOX);
        assertThat(verified.transaction().transactionId()).isEqualTo("2000000123");
        assertThat(verified.renewal().autoRenew()).isTrue();
        assertThat(verified.renewal().gracePeriodExpiresAt()).isEqualTo(EXPIRES.plusSeconds(16L * 24 * 3600));
        assertThat(verified.originalTransactionId()).isEqualTo("2000000100");
    }

    @Test
    void refusesANotificationNotSignedByApple() {
        Map<String, Object> notification = new HashMap<>();
        notification.put("notificationType", "REFUND");
        notification.put("notificationUUID", "forged");
        notification.put("signedDate", PURCHASED.toEpochMilli());
        notification.put("data", Map.of("environment", "Sandbox", "bundleId", BUNDLE_ID));

        assertThatThrownBy(() -> sandboxOnly().verifyNotification(chain.signWithAnotherKey(notification)))
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.INVALID_TRANSACTION);
    }

    /** 운영 알림에는 앱 번호가 실려 온다. 운영 검증기가 그것까지 확인한다. */
    @Test
    void readsAProductionNotificationWithTheProductionVerifier() {
        VerifiedNotification verified =
                productionAndSandbox().verifyNotification(chain.sign(notification("Production", APP_APPLE_ID)));

        assertThat(verified.environment()).isEqualTo(StoreEnvironment.PRODUCTION);
        assertThat(verified.transaction().environment()).isEqualTo(StoreEnvironment.PRODUCTION);
    }

    /** 운영 알림인데 앱 번호가 다르면 받지 않는다 — 다른 앱의 알림이다. */
    @Test
    void refusesAProductionNotificationForAnotherApp() {
        assertThatThrownBy(
                        () -> productionAndSandbox().verifyNotification(chain.sign(notification("Production", 999L))))
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.INVALID_TRANSACTION);
    }

    @Test
    void refusesAProductionNotificationUntilTheAppIdIsConfigured() {
        assertThatThrownBy(() -> sandboxOnly().verifyNotification(chain.sign(notification("Production", APP_APPLE_ID))))
                .extracting(e -> ((StorePurchaseRejectedException) e).reason())
                .isEqualTo(Reason.INVALID_TRANSACTION);
    }

    private Map<String, Object> notification(String environment, Long appAppleId) {
        Map<String, Object> data = new HashMap<>();
        data.put("environment", environment);
        data.put("bundleId", BUNDLE_ID);
        data.put("appAppleId", appAppleId);
        data.put("signedTransactionInfo", chain.sign(transaction(environment)));
        Map<String, Object> notification = new HashMap<>();
        notification.put("notificationType", "DID_RENEW");
        notification.put("notificationUUID", "n-" + environment);
        notification.put("version", "2.0");
        notification.put("signedDate", PURCHASED.toEpochMilli());
        notification.put("data", data);
        return notification;
    }
}
