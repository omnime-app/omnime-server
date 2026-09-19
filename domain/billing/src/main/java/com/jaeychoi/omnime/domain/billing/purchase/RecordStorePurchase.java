package com.jaeychoi.omnime.domain.billing.purchase;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException.Reason;

import lombok.RequiredArgsConstructor;

/**
 * 앱이 구매·복원 직후 보낸 거래를 받아 둔다. <b>권한은 이것을 지나야만 생긴다.</b>
 *
 * <p>같은 거래가 여러 번 온다 — 앱이 다시 보내고(끝내지 못한 거래는 앱을 열 때마다 다시 온다), 복원 버튼이
 * 보내고, 나중에는 Apple 알림도 같은 거래를 싣는다. 거래 ID로 한 번만 반영하고, 다시 온 것은 바뀔 수
 * 있는 값(환불로 거둔 시각)만 새로 쓴다.
 */
@RequiredArgsConstructor
public class RecordStorePurchase {

    private final StoreTransactionVerifier verifier;
    private final ProductCatalog products;
    private final StorePurchaseRepository purchases;
    private final Clock clock;

    public StorePurchase record(UUID userId, String signedTransaction) {
        return apply(userId, verifier.verify(signedTransaction))
                .orElseThrow(() -> new IllegalStateException("purchaser vanished while recording: " + userId));
    }

    /**
     * 검증을 마친 거래를 {@code owner}의 것으로 받아 둔다. 앱이 보낸 것과 Apple 알림이 실어 온 것이 같은 규칙을
     * 지난다 — 두 길이 따로 판정하면 한쪽으로만 들어온 가족 공유 구매가 권한을 켠다.
     *
     * @return 받아 둔 거래. 주인 계정이 이미 없으면 빈 값
     */
    public Optional<StorePurchase> apply(UUID userId, VerifiedTransaction transaction) {
        if (transaction.familyShared()) {
            throw new StorePurchaseRejectedException(Reason.FAMILY_SHARED, "가족 공유로 받은 구매는 쓸 수 없어요");
        }
        Entitlement entitlement = products.entitlementOf(transaction.productId())
                .orElseThrow(() -> new StorePurchaseRejectedException(
                        Reason.UNKNOWN_PRODUCT, "판매하지 않는 상품이에요: " + transaction.productId()));
        requireOwnedBy(userId, transaction);

        Optional<StorePurchase> existing = purchases.findByTransactionId(transaction.transactionId());
        if (existing.isPresent()) {
            return purchases.save(existing.get().refreshedBy(transaction));
        }
        return purchases.save(StorePurchase.record(userId, transaction, entitlement, clock.instant()));
    }

    /**
     * 산 사람만 가진다. 구매할 때 앱이 실은 사용자 ID가 가장 확실하다. 그것이 없으면(오래된 구매) 이 구독을
     * 이미 가진 사람이 있는지 본다 — 같은 Apple ID로 다른 Omnime 계정에 로그인해 복원하면 구독이 계정을
     * 옮겨 다니게 되기 때문이다. 옮겨야 하는 사정은 문의로 받아 관리자가 처리한다.
     */
    private void requireOwnedBy(UUID userId, VerifiedTransaction transaction) {
        if (transaction.appAccountToken() != null
                && !transaction.appAccountToken().equals(userId)) {
            throw otherAccount();
        }
        purchases
                .findOwnerOfOriginalTransaction(transaction.originalTransactionId())
                .filter(owner -> !owner.equals(userId))
                .ifPresent(owner -> {
                    throw otherAccount();
                });
    }

    private static StorePurchaseRejectedException otherAccount() {
        return new StorePurchaseRejectedException(Reason.OTHER_ACCOUNT, "다른 계정에서 구매한 항목이에요");
    }
}
