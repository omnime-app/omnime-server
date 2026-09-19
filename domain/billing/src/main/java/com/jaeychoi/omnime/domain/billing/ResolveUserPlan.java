package com.jaeychoi.omnime.domain.billing;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrant;
import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrantRepository;
import com.jaeychoi.omnime.domain.billing.notification.SubscriptionState;
import com.jaeychoi.omnime.domain.billing.notification.SubscriptionStateRepository;
import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;
import com.jaeychoi.omnime.domain.billing.purchase.RefundPolicy;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchase;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRepository;

import lombok.RequiredArgsConstructor;

/**
 * 이 사람이 지금 어느 요금제인지 정하는 <b>유일한 자리</b>.
 *
 * <p>해석 수·연동 수·방 수를 막는 자리도, 앱에 요금제를 알려 주는 자리도 모두 이것을 본다. 두 곳이 따로
 * 판정하면 "화면은 Plus라는데 막힌다"가 난다.
 *
 * <p>판정은 받아 둔 거래와 관리자가 준 권한에서만 한다. 지금 유효한 Plus 거래가 하나라도 있으면 Plus이고,
 * 끝나는 시각은 그중 가장 늦은 것이다. 구독이 없고 관리자가 준 Plus만 있으면 그것이다. 광고 제거는 요금제와
 * 따로 본다.
 */
@RequiredArgsConstructor
public class ResolveUserPlan {

    private final PlanCatalog catalog;
    private final StorePurchaseRepository purchases;
    private final SubscriptionStateRepository subscriptions;
    private final EntitlementGrantRepository grants;
    private final RefundPolicy refundPolicy;
    private final Clock clock;

    public UserPlan of(UUID userId) {
        Instant now = clock.instant();
        List<StorePurchase> active = purchases.findAllByUserId(userId).stream()
                .filter(purchase -> purchase.grantsAccessAt(now, refundPolicy))
                .toList();
        List<EntitlementGrant> granted = grants.findAllByUserId(userId).stream()
                .filter(grant -> grant.activeAt(now))
                .toList();
        boolean adFree = active.stream().anyMatch(purchase -> purchase.entitlement() == Entitlement.AD_FREE)
                || granted.stream().anyMatch(grant -> grant.entitlement() == Entitlement.AD_FREE);

        Optional<UserPlan> subscribed = active.stream()
                .filter(purchase -> purchase.entitlement() == Entitlement.PLUS)
                .map(StorePurchase::expiresAt)
                .max(Comparator.naturalOrder())
                .or(() -> gracePeriodEnd(userId, now))
                .map(expiresAt -> plus(PlanSource.SUBSCRIPTION, expiresAt, adFree));
        return subscribed
                .or(() -> granted.stream()
                        .filter(grant -> grant.entitlement() == Entitlement.PLUS)
                        .map(EntitlementGrant::endsAt)
                        .max(Comparator.naturalOrder())
                        .map(endsAt -> plus(PlanSource.GRANT, endsAt, adFree)))
                .orElseGet(() -> free(adFree));
    }

    /**
     * 갱신 결제가 실패했지만 Apple이 유예를 준 구독. 기간은 지났어도 유예가 끝날 때까지 Plus다 — 카드가 만료된
     * 것만으로 쓰던 것을 곧바로 잃지 않게 하려는 것이 유예의 뜻이다. 유예 안에 결제되면 새 거래가 와서 그대로
     * 이어지고, 끝까지 실패하면 이 날짜가 지나며 무료가 된다.
     */
    private Optional<Instant> gracePeriodEnd(UUID userId, Instant now) {
        return subscriptions.findAllByUserId(userId).stream()
                .filter(state -> state.inGracePeriodAt(now))
                .map(SubscriptionState::gracePeriodExpiresAt)
                .max(Comparator.naturalOrder());
    }

    private UserPlan plus(PlanSource source, Instant expiresAt, boolean boughtAdFree) {
        PlanLimits limits = catalog.limitsOf(PlanId.PLUS);
        return new UserPlan(PlanId.PLUS, limits, source, expiresAt, limits.adFree() || boughtAdFree);
    }

    private UserPlan free(boolean boughtAdFree) {
        PlanLimits limits = catalog.limitsOf(PlanId.FREE);
        return new UserPlan(PlanId.FREE, limits, PlanSource.DEFAULT, null, limits.adFree() || boughtAdFree);
    }
}
