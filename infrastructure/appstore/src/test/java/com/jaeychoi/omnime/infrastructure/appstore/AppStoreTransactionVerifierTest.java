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
import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException.Reason;
import com.jaeychoi.omnime.domain.billing.purchase.VerifiedTransaction;

class AppStoreTransactionVerifierTest {

    private static final String BUNDLE_ID = "com.jaeychoi.omnime";
    private static final long APP_APPLE_ID = 1234567890L;
    private static final Instant PURCHASED = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant EXPIRES = Instant.parse("2026-10-01T00:00:00Z");
    private static final UUID BUYER = UUID.randomUUID();

    private final FakeAppleChain chain = new FakeAppleChain();

    private SignedDataVerifier verifierFor(Environment environment, Long appAppleId) {
        return new SignedDataVerifier(Set.of(chain.rootCertificate()), BUNDLE_ID, appAppleId, environment, false);
    }

    private AppStoreTransactionVerifier sandboxOnly() {
        return new AppStoreTransactionVerifier(null, verifierFor(Environment.SANDBOX, null));
    }

    private AppStoreTransactionVerifier productionAndSandbox() {
        return new AppStoreTransactionVerifier(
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
        AppStoreTransactionVerifier verifier = productionAndSandbox();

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
}
