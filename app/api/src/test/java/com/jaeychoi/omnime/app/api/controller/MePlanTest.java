package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.billing.PlanCatalog;
import com.jaeychoi.omnime.domain.billing.PlanId;
import com.jaeychoi.omnime.domain.billing.PlanLimits;
import com.jaeychoi.omnime.domain.billing.ResolveUserPlan;
import com.jaeychoi.omnime.domain.billing.grant.InMemoryEntitlementGrants;
import com.jaeychoi.omnime.domain.billing.notification.InMemorySubscriptionStates;
import com.jaeychoi.omnime.domain.billing.purchase.InMemoryStorePurchases;
import com.jaeychoi.omnime.domain.billing.purchase.ProductCatalog;
import com.jaeychoi.omnime.domain.billing.purchase.RefundPolicy;
import com.jaeychoi.omnime.domain.roster.RosterLimits;

/**
 * 요금제 응답의 모양. 앱이 음성 한 번의 길이와 광고 표시를 이 본문에서 읽으므로 필드 이름이 계약이다.
 */
class MePlanTest {

    private static final PlanLimits.Sharing SHARING = new PlanLimits.Sharing(10, 3, List.of(Duration.ofHours(1)), 1);

    private static final UUID USER_ID = UUID.randomUUID();

    private final PlanCatalog catalog = new PlanCatalog(Map.of(
            PlanId.FREE,
                    new PlanLimits(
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
                            10),
            PlanId.PLUS,
                    new PlanLimits(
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
                            10)));

    private final ResolveUserPlan plans = new ResolveUserPlan(
            catalog,
            new InMemoryStorePurchases(),
            new InMemorySubscriptionStates(),
            new InMemoryEntitlementGrants(),
            RefundPolicy.KEEP_UNTIL_PERIOD_ENDS,
            Clock.fixed(Instant.parse("2026-09-19T00:00:00Z"), ZoneOffset.UTC));

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
                    // 요금제만 부른다. 프로필·사용량은 이 계약과 관계가 없다.
                    new MeController(
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            plans,
                            new ProductCatalog(Map.of()),
                            null,
                            null,
                            TestGuards.allowing(),
                            new RosterLimits(20, 1240, 62)))
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID, Instant.parse("2026-09-19T00:00:00Z")))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void anyoneWithoutAPurchaseIsOnTheFreePlanAndCannotBuyYet() throws Exception {
        mockMvc.perform(get("/v1/me/plan"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("free"))
                .andExpect(jsonPath("$.source").value("DEFAULT"))
                .andExpect(jsonPath("$.expiresAt").doesNotExist())
                .andExpect(jsonPath("$.adFree").value(false))
                .andExpect(jsonPath("$.purchasable").value(false))
                .andExpect(jsonPath("$.limits.monthlyInterpretations").value(30))
                .andExpect(jsonPath("$.limits.maxIntegrations").value(1))
                .andExpect(jsonPath("$.limits.maxRoomsPerIntegration").value(3))
                .andExpect(jsonPath("$.limits.voiceSeconds").value(30))
                .andExpect(jsonPath("$.limits.voiceCharacters").value(1000))
                .andExpect(jsonPath("$.limits.maxStepsPerSchedule").value(10))
                .andExpect(jsonPath("$.limits.maxNotesLength").value(500))
                .andExpect(jsonPath("$.limits.maxMemos").value(30))
                .andExpect(jsonPath("$.limits.maxMemoLength").value(500))
                .andExpect(jsonPath("$.limits.maxInterpretationTextLength").value(1000))
                .andExpect(jsonPath("$.limits.maxTeams").value(5))
                .andExpect(jsonPath("$.limits.maxMembersPerTeam").value(10))
                .andExpect(jsonPath("$.limits.maxRosterMembers").value(20))
                .andExpect(jsonPath("$.limits.maxRosterPeriodDays").value(62))
                .andExpect(jsonPath("$.limits.maxRosterMemberDays").value(1240));
    }
}
