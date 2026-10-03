package com.jaeychoi.omnime.domain.billing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrant;
import com.jaeychoi.omnime.domain.billing.grant.InMemoryEntitlementGrants;
import com.jaeychoi.omnime.domain.billing.notification.InMemorySubscriptionStates;
import com.jaeychoi.omnime.domain.billing.notification.SubscriptionState;
import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;
import com.jaeychoi.omnime.domain.billing.purchase.InMemoryStorePurchases;
import com.jaeychoi.omnime.domain.billing.purchase.RefundPolicy;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchase;
import com.jaeychoi.omnime.domain.billing.purchase.Transactions;
import com.jaeychoi.omnime.domain.billing.purchase.VerifiedTransaction;

class ResolveUserPlanTest {

    private static final PlanLimits.Sharing SHARING = new PlanLimits.Sharing(10, 3, List.of(Duration.ofHours(1)), 1);

    private static final Instant BOUGHT = Instant.parse("2026-09-01T00:00:00Z");
    private static final UUID USER = UUID.randomUUID();
    private static final PlanLimits FREE = new PlanLimits(
            30,
            1,
            3,
            30,
            1000,
            5,
            10,
            500,
            30,
            500,
            1000,
            false,
            Duration.ofHours(1),
            Duration.ofHours(2),
            SHARING,
            5,
            10);
    private static final PlanLimits PLUS = new PlanLimits(
            300,
            3,
            20,
            180,
            5000,
            5,
            20,
            1500,
            100,
            1500,
            3000,
            true,
            Duration.ofMinutes(10),
            Duration.ofMinutes(30),
            SHARING,
            5,
            10);

    private final InMemoryStorePurchases purchases = new InMemoryStorePurchases();
    private final InMemorySubscriptionStates subscriptions = new InMemorySubscriptionStates();
    private final InMemoryEntitlementGrants grants = new InMemoryEntitlementGrants();
    private final PlanCatalog catalog = new PlanCatalog(Map.of(PlanId.FREE, FREE, PlanId.PLUS, PLUS));

    private UserPlan planAt(Instant now, RefundPolicy policy) {
        return new ResolveUserPlan(catalog, purchases, subscriptions, grants, policy, Clock.fixed(now, ZoneOffset.UTC))
                .of(USER);
    }

    private void bought(VerifiedTransaction transaction, Entitlement entitlement) {
        purchases.save(StorePurchase.record(USER, transaction, entitlement, BOUGHT));
    }

    @Test
    void isFreeWithoutAnyPurchase() {
        UserPlan plan = planAt(BOUGHT, RefundPolicy.REVOKE_IMMEDIATELY);

        assertThat(plan.plan()).isEqualTo(PlanId.FREE);
        assertThat(plan.source()).isEqualTo(PlanSource.DEFAULT);
        assertThat(plan.adFree()).isFalse();
    }

    @Test
    void isPlusUntilThePaidPeriodEndsAndFreeAfter() {
        VerifiedTransaction monthly = Transactions.monthly(USER, "t-1", BOUGHT);
        bought(monthly, Entitlement.PLUS);

        UserPlan during = planAt(BOUGHT.plus(Duration.ofDays(29)), RefundPolicy.REVOKE_IMMEDIATELY);
        UserPlan after = planAt(monthly.expiresAt(), RefundPolicy.REVOKE_IMMEDIATELY);

        assertThat(during.plan()).isEqualTo(PlanId.PLUS);
        assertThat(during.source()).isEqualTo(PlanSource.SUBSCRIPTION);
        assertThat(during.expiresAt()).isEqualTo(monthly.expiresAt());
        assertThat(during.limits()).isEqualTo(PLUS);
        assertThat(during.adFree()).as("Plus에는 광고가 없다").isTrue();
        assertThat(after.plan()).isEqualTo(PlanId.FREE);
    }

    /** 갱신마다 거래가 하나씩 는다. 끝나는 시각은 가장 늦은 것이다. */
    @Test
    void endsWithTheLatestRenewal() {
        bought(Transactions.monthly(USER, "t-1", BOUGHT), Entitlement.PLUS);
        VerifiedTransaction renewal = Transactions.monthly(USER, "t-2", BOUGHT.plus(Duration.ofDays(30)));
        bought(renewal, Entitlement.PLUS);

        assertThat(planAt(BOUGHT.plus(Duration.ofDays(40)), RefundPolicy.REVOKE_IMMEDIATELY)
                        .expiresAt())
                .isEqualTo(renewal.expiresAt());
    }

    @Test
    void aRefundTakesPlusAwayAtOnceWhenThePolicySaysSo() {
        VerifiedTransaction monthly = Transactions.monthly(USER, "t-1", BOUGHT);
        bought(Transactions.revoked(monthly, BOUGHT.plus(Duration.ofDays(3))), Entitlement.PLUS);

        assertThat(planAt(BOUGHT.plus(Duration.ofDays(4)), RefundPolicy.REVOKE_IMMEDIATELY)
                        .plan())
                .isEqualTo(PlanId.FREE);
        assertThat(planAt(BOUGHT.plus(Duration.ofDays(4)), RefundPolicy.KEEP_UNTIL_PERIOD_ENDS)
                        .plan())
                .as("기간 끝까지 두는 정책이면 결제한 기간은 남는다")
                .isEqualTo(PlanId.PLUS);
    }

    /** 갱신 결제가 실패해도 Apple이 준 유예가 끝날 때까지는 Plus다. 유예가 지나면 무료다. */
    @Test
    void staysPlusThroughTheBillingGracePeriod() {
        VerifiedTransaction monthly = Transactions.monthly(USER, "t-1", BOUGHT);
        bought(monthly, Entitlement.PLUS);
        Instant graceEnds = monthly.expiresAt().plus(Duration.ofDays(16));
        subscriptions.save(new SubscriptionState(monthly.originalTransactionId(), USER, true, graceEnds, BOUGHT));

        UserPlan inGrace = planAt(monthly.expiresAt().plus(Duration.ofDays(3)), RefundPolicy.REVOKE_IMMEDIATELY);
        UserPlan afterGrace = planAt(graceEnds, RefundPolicy.REVOKE_IMMEDIATELY);

        assertThat(inGrace.plan()).isEqualTo(PlanId.PLUS);
        assertThat(inGrace.expiresAt()).isEqualTo(graceEnds);
        assertThat(afterGrace.plan()).isEqualTo(PlanId.FREE);
    }

    /** 광고 제거는 요금제와 따로다. 무료라도 광고가 없고, 환불되면 기간이 없어 곧바로 되돌아간다. */
    @Test
    void adFreeStandsApartFromThePlanAndGoesAwayOnRefund() {
        VerifiedTransaction adFree = Transactions.adFree(USER, "t-9", BOUGHT);
        bought(adFree, Entitlement.AD_FREE);

        UserPlan kept = planAt(BOUGHT.plus(Duration.ofDays(400)), RefundPolicy.KEEP_UNTIL_PERIOD_ENDS);
        assertThat(kept.plan()).isEqualTo(PlanId.FREE);
        assertThat(kept.adFree()).isTrue();

        bought(Transactions.revoked(adFree, BOUGHT.plus(Duration.ofDays(1))), Entitlement.AD_FREE);
        assertThat(planAt(BOUGHT.plus(Duration.ofDays(2)), RefundPolicy.KEEP_UNTIL_PERIOD_ENDS)
                        .adFree())
                .isFalse();
    }

    /** 구독이 없어도 관리자가 준 Plus가 있으면 그 기한까지 Plus다. 이유는 GRANT로 남는다. */
    @Test
    void isPlusWhileAnAdminGrantLasts() {
        Instant ends = BOUGHT.plus(Duration.ofDays(14));
        grants.save(new EntitlementGrant(
                UUID.randomUUID(), USER, Entitlement.PLUS, BOUGHT, ends, "결제 반영 지연 보상", UUID.randomUUID(), null));

        UserPlan during = planAt(BOUGHT.plus(Duration.ofDays(1)), RefundPolicy.REVOKE_IMMEDIATELY);

        assertThat(during.plan()).isEqualTo(PlanId.PLUS);
        assertThat(during.source()).isEqualTo(PlanSource.GRANT);
        assertThat(during.expiresAt()).isEqualTo(ends);
        assertThat(planAt(ends, RefundPolicy.REVOKE_IMMEDIATELY).plan()).isEqualTo(PlanId.FREE);
    }

    /** 구독과 관리자 권한이 함께 있으면 구독이 이유다 — 결제 문의에 답할 때 "왜 Plus인가"가 구독이어야 맞다. */
    @Test
    void preferTheSubscriptionAsTheReasonWhenBothExist() {
        bought(Transactions.monthly(USER, "t-1", BOUGHT), Entitlement.PLUS);
        grants.save(new EntitlementGrant(
                UUID.randomUUID(),
                USER,
                Entitlement.PLUS,
                BOUGHT,
                BOUGHT.plus(Duration.ofDays(90)),
                "보상",
                UUID.randomUUID(),
                null));

        assertThat(planAt(BOUGHT.plus(Duration.ofDays(1)), RefundPolicy.REVOKE_IMMEDIATELY)
                        .source())
                .isEqualTo(PlanSource.SUBSCRIPTION);
    }
}
