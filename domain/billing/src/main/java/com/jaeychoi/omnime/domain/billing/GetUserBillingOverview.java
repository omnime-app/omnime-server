package com.jaeychoi.omnime.domain.billing;

import java.util.Comparator;
import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrant;
import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrantRepository;
import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationLog;
import com.jaeychoi.omnime.domain.billing.notification.SubscriptionStateRepository;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchase;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRepository;

import lombok.RequiredArgsConstructor;

/** 한 사람의 결제 전부. 거래와 권한은 최근 것부터, 알림은 최근 {@value #NOTIFICATION_LIMIT}건만. */
@RequiredArgsConstructor
public class GetUserBillingOverview {

    static final int NOTIFICATION_LIMIT = 50;

    private final ResolveUserPlan plans;
    private final StorePurchaseRepository purchases;
    private final SubscriptionStateRepository subscriptions;
    private final EntitlementGrantRepository grants;
    private final StoreNotificationLog notifications;

    public UserBillingOverview of(UUID userId) {
        return new UserBillingOverview(
                plans.of(userId),
                purchases.findAllByUserId(userId).stream()
                        .sorted(Comparator.comparing(StorePurchase::purchasedAt).reversed())
                        .toList(),
                subscriptions.findAllByUserId(userId),
                grants.findAllByUserId(userId).stream()
                        .sorted(Comparator.comparing(EntitlementGrant::startsAt).reversed())
                        .toList(),
                notifications.findByUserId(userId, NOTIFICATION_LIMIT));
    }
}
