package com.jaeychoi.omnime.infrastructure.appstore;

import java.time.Instant;

import com.apple.itunes.storekit.model.Environment;
import com.apple.itunes.storekit.model.InAppOwnershipType;
import com.apple.itunes.storekit.model.JWSTransactionDecodedPayload;
import com.apple.itunes.storekit.model.OfferDiscountType;
import com.apple.itunes.storekit.verification.SignedDataVerifier;
import com.apple.itunes.storekit.verification.VerificationException;
import com.apple.itunes.storekit.verification.VerificationStatus;
import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException.Reason;
import com.jaeychoi.omnime.domain.billing.purchase.StoreTransactionVerifier;
import com.jaeychoi.omnime.domain.billing.purchase.VerifiedTransaction;

/**
 * 앱이 보낸 서명된 거래를 Apple 인증서 사슬로 검증한다.
 *
 * <p><b>운영으로 먼저, 안 되면 샌드박스로.</b> Apple이 권하는 순서다. TestFlight 구매는 샌드박스 거래인데 운영
 * 서버로 오고, 운영 검증기는 그것을 "환경이 다르다"로 돌려보낸다. 그때만 샌드박스로 다시 본다 — 서명이 틀린
 * 것까지 다시 보지는 않는다.
 *
 * <p>운영 검증기는 없을 수 있다. 앱 번호({@code appAppleId})는 앱이 출시돼야 생기므로, 그 전에는 샌드박스
 * 거래만 받는다.
 */
final class AppStoreTransactionVerifier implements StoreTransactionVerifier {

    private final SignedDataVerifier production;
    private final SignedDataVerifier sandbox;

    AppStoreTransactionVerifier(SignedDataVerifier production, SignedDataVerifier sandbox) {
        this.production = production;
        this.sandbox = sandbox;
    }

    @Override
    public VerifiedTransaction verify(String signedTransaction) {
        return map(decode(signedTransaction));
    }

    private JWSTransactionDecodedPayload decode(String signedTransaction) {
        if (production != null) {
            try {
                return production.verifyAndDecodeTransaction(signedTransaction);
            } catch (VerificationException e) {
                if (e.getStatus() != VerificationStatus.INVALID_ENVIRONMENT) {
                    throw rejected(e);
                }
            }
        }
        try {
            return sandbox.verifyAndDecodeTransaction(signedTransaction);
        } catch (VerificationException e) {
            throw rejected(e);
        }
    }

    private static VerifiedTransaction map(JWSTransactionDecodedPayload payload) {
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

    private static Instant instant(Long epochMillis) {
        return epochMillis == null ? null : Instant.ofEpochMilli(epochMillis);
    }

    private static StorePurchaseRejectedException rejected(VerificationException e) {
        return new StorePurchaseRejectedException(
                Reason.INVALID_TRANSACTION, "확인할 수 없는 거래예요 (" + e.getStatus() + ")", e);
    }
}
