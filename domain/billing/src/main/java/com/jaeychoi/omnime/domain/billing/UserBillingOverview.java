package com.jaeychoi.omnime.domain.billing;

import java.util.List;

import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrant;
import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationRecord;
import com.jaeychoi.omnime.domain.billing.notification.SubscriptionState;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchase;

/**
 * 관리 콘솔이 한 사람의 결제를 볼 때 필요한 전부. 결제 문의("샀는데 안 돼요", "해지했는데 돈이 나갔어요")에
 * 답하려면 지금 요금제만이 아니라 거래·구독 상태·Apple 알림 이력을 함께 봐야 한다.
 */
public record UserBillingOverview(
        UserPlan plan,
        List<StorePurchase> purchases,
        List<SubscriptionState> subscriptions,
        List<EntitlementGrant> grants,
        List<StoreNotificationRecord> notifications) {}
