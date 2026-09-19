package com.jaeychoi.omnime.domain.billing.notification;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.purchase.RecordStorePurchase;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRepository;
import com.jaeychoi.omnime.domain.billing.purchase.VerifiedTransaction;

import lombok.RequiredArgsConstructor;

/**
 * Apple 서버 알림을 받아 반영한다. <b>앱이 꺼져 있어도 구독이 바뀌는 길</b>이다 — 갱신, 만료, 환불, 결제 실패
 * 유예, 해지 예정이 모두 여기로 온다.
 *
 * <p>알림마다 다르게 분기하지 않는다. 알림에는 그 순간의 거래와 갱신 정보가 실려 오므로, 그것을 받아 두면
 * 요금제 판정({@link com.jaeychoi.omnime.domain.billing.ResolveUserPlan})이 알아서 따라온다. 갱신은 새 거래가
 * 생기는 것이고, 환불은 거래에 거둔 시각이 붙는 것이고, 만료는 끝나는 시각이 지나는 것이다. 종류는 이력에만
 * 남긴다.
 *
 * <p>Apple은 200을 받지 못하면 같은 알림을 다시 보낸다. 알림 ID로 한 번만 처리한다.
 */
@RequiredArgsConstructor
public class HandleStoreNotification {

    private final StoreNotificationVerifier verifier;
    private final StoreNotificationLog log;
    private final RecordStorePurchase recordStorePurchase;
    private final StorePurchaseRepository purchases;
    private final SubscriptionStateRepository subscriptions;
    private final Clock clock;

    public Outcome handle(String signedPayload) {
        VerifiedNotification notification = verifier.verifyNotification(signedPayload);
        boolean fresh = log.recordIfNew(new StoreNotificationRecord(
                notification.notificationId(),
                notification.type(),
                notification.subtype(),
                notification.environment(),
                notification.originalTransactionId(),
                null,
                null,
                notification.signedAt(),
                clock.instant()));
        if (!fresh) {
            return Outcome.DUPLICATE;
        }
        Optional<UUID> owner = ownerOf(notification);
        Outcome outcome = owner.map(userId -> apply(userId, notification)).orElse(Outcome.UNOWNED);
        log.complete(notification.notificationId(), owner.orElse(null), outcome.name());
        return outcome;
    }

    private Outcome apply(UUID userId, VerifiedNotification notification) {
        if (notification.transaction() != null) {
            try {
                if (recordStorePurchase
                        .apply(userId, notification.transaction())
                        .isEmpty()) {
                    return Outcome.UNOWNED;
                }
            } catch (StorePurchaseRejectedException e) {
                // 가족 공유·파는 상품이 아닌 것·다른 계정의 것. Apple에는 받았다고 답하고 이력에만 남긴다 —
                // 다시 보내도 결과가 같다.
                return Outcome.REJECTED;
            }
        }
        VerifiedRenewal renewal = notification.renewal();
        if (renewal != null) {
            subscriptions.save(new SubscriptionState(
                    renewal.originalTransactionId(),
                    userId,
                    renewal.autoRenew(),
                    renewal.gracePeriodExpiresAt(),
                    notification.signedAt()));
        }
        return Outcome.APPLIED;
    }

    /**
     * 누구의 구독인지. 구매할 때 앱이 실은 사용자 ID가 가장 확실하고, 없으면 이미 받아 둔 같은 구독의 주인을 본다.
     * 둘 다 없으면 앱이 아직 거래를 보내지 않은 것이다 — 앱이 보내는 순간 같은 거래가 반영되므로 여기서는
     * 기록만 남긴다.
     */
    private Optional<UUID> ownerOf(VerifiedNotification notification) {
        VerifiedTransaction transaction = notification.transaction();
        if (transaction != null && transaction.appAccountToken() != null) {
            return Optional.of(transaction.appAccountToken());
        }
        VerifiedRenewal renewal = notification.renewal();
        if (renewal != null && renewal.appAccountToken() != null) {
            return Optional.of(renewal.appAccountToken());
        }
        String original = notification.originalTransactionId();
        return original == null ? Optional.empty() : purchases.findOwnerOfOriginalTransaction(original);
    }

    public enum Outcome {
        /** 반영했다. */
        APPLIED,
        /** 이미 처리한 알림이다. */
        DUPLICATE,
        /** 누구의 것인지 아직 모른다(앱이 거래를 보내기 전) 또는 주인 계정이 없다. */
        UNOWNED,
        /** 받지 않는 거래다(가족 공유 등). */
        REJECTED
    }
}
