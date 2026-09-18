package com.jaeychoi.omnime.domain.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class PlanCatalogTest {

    private static final PlanLimits FREE = new PlanLimits(30, 1, 3, 30, 1000, false);
    private static final PlanLimits PLUS = new PlanLimits(300, 3, 20, 180, 5000, true);

    @Test
    void refusesToStartWhenAPlanHasNoLimits() {
        assertThatThrownBy(() -> new PlanCatalog(Map.of(PlanId.FREE, FREE)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("plus");
    }

    @Test
    void refusesALimitOfZeroBecauseItSilentlyMakesAPlanThatCanDoNothing() {
        assertThatThrownBy(() -> new PlanLimits(0, 1, 3, 30, 1000, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("monthlyInterpretations");
    }

    @Test
    void everyoneIsOnTheFreePlanUntilPurchasesAreRecorded() {
        ResolveUserPlan plans = new ResolveUserPlan(new PlanCatalog(Map.of(PlanId.FREE, FREE, PlanId.PLUS, PLUS)));

        UserPlan plan = plans.of(UUID.randomUUID());

        assertThat(plan.plan()).isEqualTo(PlanId.FREE);
        assertThat(plan.source()).isEqualTo(PlanSource.DEFAULT);
        assertThat(plan.limits()).isEqualTo(FREE);
        assertThat(plan.expiresAt()).isNull();
        assertThat(plan.adFree()).isFalse();
    }
}
