package com.jaeychoi.omnime.infrastructure.appstore;

import java.time.Instant;
import java.util.Map;

import com.apple.itunes.storekit.model.AutoRenewStatus;
import com.apple.itunes.storekit.model.Data;
import com.apple.itunes.storekit.model.Environment;
import com.apple.itunes.storekit.model.InAppOwnershipType;
import com.apple.itunes.storekit.model.JWSRenewalInfoDecodedPayload;
import com.apple.itunes.storekit.model.JWSTransactionDecodedPayload;
import com.apple.itunes.storekit.model.OfferDiscountType;
import com.apple.itunes.storekit.model.ResponseBodyV2DecodedPayload;
import com.apple.itunes.storekit.verification.SignedDataVerifier;
import com.apple.itunes.storekit.verification.VerificationException;
import com.apple.itunes.storekit.verification.VerificationStatus;
import com.auth0.jwt.JWT;
import com.auth0.jwt.exceptions.JWTDecodeException;
import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationVerifier;
import com.jaeychoi.omnime.domain.billing.notification.VerifiedNotification;
import com.jaeychoi.omnime.domain.billing.notification.VerifiedRenewal;
import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException.Reason;
import com.jaeychoi.omnime.domain.billing.purchase.StoreTransactionVerifier;
import com.jaeychoi.omnime.domain.billing.purchase.VerifiedTransaction;

/**
 * 앱이 보낸 거래와 Apple 서버 알림을 Apple 인증서 사슬로 검증한다.
 *
 * <p><b>운영으로 먼저, 안 되면 샌드박스로.</b> Apple이 권하는 순서다. TestFlight 구매는 샌드박스 거래인데 운영
 * 서버로 오고, 운영 검증기는 그것을 "환경이 다르다"로 돌려보낸다. 그때만 샌드박스로 다시 본다 — 서명이 틀린
 * 것까지 다시 보지는 않는다.
 *
 * <p>운영 검증기는 없을 수 있다. 앱 번호({@code appAppleId})는 앱이 출시돼야 생기므로, 그 전에는 샌드박스만
 * 받는다.
 */
final class AppStoreVerifier implements StoreTransactionVerifier, StoreNotificationVerifier {

    private final SignedDataVerifier production;
    private final SignedDataVerifier sandbox;

    AppStoreVerifier(SignedDataVerifier production, SignedDataVerifier sandbox) {
        this.production = production;
        this.sandbox = sandbox;
    }

    @Override
    public VerifiedTransaction verify(String signedTransaction) {
        return transactionOf(inEitherEnvironment(verifier -> verifier.verifyAndDecodeTransaction(signedTransaction)));
    }

    /**
     * 알림은 <b>적힌 환경을 먼저 읽고 그 환경의 검증기로</b> 검증한다. 거래처럼 "운영으로 해 보고 안 되면
     * 샌드박스"로 가면 안 된다 — 샌드박스 알림에는 앱 번호가 없어서 운영 검증기가 "환경이 다르다"가 아니라 "앱이
     * 다르다"로 거절하고, 샌드박스로 넘어갈 기회가 없다. 읽은 환경은 서명을 믿기 전의 값이지만, 고른 검증기가
     * 서명과 환경을 끝까지 다시 확인하므로 거짓 환경을 적어 봐야 통과하지 못한다.
     *
     * <p>알림 안의 거래와 갱신 정보도 서명돼 있다. <b>알림을 검증한 그 검증기로</b> 푼다.
     */
    @Override
    public VerifiedNotification verifyNotification(String signedPayload) {
        SignedDataVerifier verifier = notificationVerifierFor(signedPayload);
        try {
            ResponseBodyV2DecodedPayload payload = verifier.verifyAndDecodeNotification(signedPayload);
            Data data = payload.getData();
            VerifiedTransaction transaction = data == null || data.getSignedTransactionInfo() == null
                    ? null
                    : transactionOf(verifier.verifyAndDecodeTransaction(data.getSignedTransactionInfo()));
            VerifiedRenewal renewal = data == null || data.getSignedRenewalInfo() == null
                    ? null
                    : renewalOf(verifier.verifyAndDecodeRenewalInfo(data.getSignedRenewalInfo()));
            return new VerifiedNotification(
                    payload.getNotificationUUID(),
                    payload.getRawNotificationType(),
                    payload.getRawSubtype(),
                    data != null && data.getEnvironment() == Environment.PRODUCTION
                            ? StoreEnvironment.PRODUCTION
                            : StoreEnvironment.SANDBOX,
                    instant(payload.getSignedDate()),
                    transaction,
                    renewal);
        } catch (VerificationException e) {
            throw rejected(e);
        }
    }

    private <T> T inEitherEnvironment(Decoder<T> decoder) {
        if (production != null) {
            try {
                return decoder.decode(production);
            } catch (VerificationException e) {
                if (e.getStatus() != VerificationStatus.INVALID_ENVIRONMENT) {
                    throw rejected(e);
                }
            }
        }
        try {
            return decoder.decode(sandbox);
        } catch (VerificationException e) {
            throw rejected(e);
        }
    }

    private SignedDataVerifier notificationVerifierFor(String signedPayload) {
        String environment;
        try {
            Map<String, Object> data =
                    JWT.decode(signedPayload).getClaim("data").asMap();
            environment = data == null ? null : String.valueOf(data.get("environment"));
        } catch (JWTDecodeException e) {
            throw new StorePurchaseRejectedException(Reason.INVALID_TRANSACTION, "확인할 수 없는 알림이에요", e);
        }
        if (!Environment.PRODUCTION.getValue().equals(environment)) {
            return sandbox;
        }
        if (production == null) {
            throw new StorePurchaseRejectedException(Reason.INVALID_TRANSACTION, "운영 알림을 검증할 앱 번호가 설정되지 않았어요");
        }
        return production;
    }

    private static VerifiedTransaction transactionOf(JWSTransactionDecodedPayload payload) {
        return new VerifiedTransaction(
                payload.getTransactionId(),
                payload.getOriginalTransactionId(),
                payload.getProductId(),
                payload.getAppAccountToken(),
                payload.getInAppOwnershipType() == InAppOwnershipType.FAMILY_SHARED,
                payload.getEnvironment() == Environment.PRODUCTION
                        ? StoreEnvironment.PRODUCTION
                        : StoreEnvironment.SANDBOX,
                instant(payload.getPurchaseDate()),
                instant(payload.getExpiresDate()),
                instant(payload.getRevocationDate()),
                payload.getOfferDiscountType() == OfferDiscountType.FREE_TRIAL,
                instant(payload.getSignedDate()));
    }

    private static VerifiedRenewal renewalOf(JWSRenewalInfoDecodedPayload payload) {
        return new VerifiedRenewal(
                payload.getOriginalTransactionId(),
                payload.getAppAccountToken(),
                payload.getAutoRenewStatus() == AutoRenewStatus.ON,
                instant(payload.getGracePeriodExpiresDate()));
    }

    private static Instant instant(Long epochMillis) {
        return epochMillis == null ? null : Instant.ofEpochMilli(epochMillis);
    }

    private static StorePurchaseRejectedException rejected(VerificationException e) {
        return new StorePurchaseRejectedException(
                Reason.INVALID_TRANSACTION, "확인할 수 없는 서명이에요 (" + e.getStatus() + ")", e);
    }

    @FunctionalInterface
    private interface Decoder<T> {
        T decode(SignedDataVerifier verifier) throws VerificationException;
    }
}
