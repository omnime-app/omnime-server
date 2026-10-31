package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.billing.PlanCatalog;
import com.jaeychoi.omnime.domain.billing.PlanId;
import com.jaeychoi.omnime.domain.billing.PlanLimits;
import com.jaeychoi.omnime.domain.billing.ResolveUserPlan;
import com.jaeychoi.omnime.domain.billing.grant.InMemoryEntitlementGrants;
import com.jaeychoi.omnime.domain.billing.notification.HandleStoreNotification;
import com.jaeychoi.omnime.domain.billing.notification.InMemoryStoreNotificationLog;
import com.jaeychoi.omnime.domain.billing.notification.InMemorySubscriptionStates;
import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationVerifier;
import com.jaeychoi.omnime.domain.billing.notification.VerifiedNotification;
import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;
import com.jaeychoi.omnime.domain.billing.purchase.InMemoryStorePurchases;
import com.jaeychoi.omnime.domain.billing.purchase.ProductCatalog;
import com.jaeychoi.omnime.domain.billing.purchase.RecordStorePurchase;
import com.jaeychoi.omnime.domain.billing.purchase.RefundPolicy;
import com.jaeychoi.omnime.domain.billing.purchase.StoreEnvironment;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException.Reason;
import com.jaeychoi.omnime.domain.billing.purchase.StoreTransactionVerifier;
import com.jaeychoi.omnime.domain.billing.purchase.Transactions;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;

/** 구매를 받는 자리의 계약. 앱은 응답의 요금제로 곧바로 화면을 바꾸고, 실패는 {@code code}로 가른다. */
class BillingControllerTest {

    private static final PlanLimits.Sharing SHARING = new PlanLimits.Sharing(10, 3, List.of(Duration.ofHours(1)), 1);

    private static final UUID BUYER = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-19T00:00:00Z");

    private final InMemoryStorePurchases purchases = new InMemoryStorePurchases();
    private final InMemorySubscriptionStates subscriptions = new InMemorySubscriptionStates();
    private final InMemoryStoreNotificationLog notificationLog = new InMemoryStoreNotificationLog();
    private final ProductCatalog products = new ProductCatalog(
            Map.of(Transactions.MONTHLY, Entitlement.PLUS, Transactions.AD_FREE, Entitlement.AD_FREE));
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ResolveUserPlan plans = new ResolveUserPlan(
            new PlanCatalog(Map.of(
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
                                    10))),
            purchases,
            subscriptions,
            new InMemoryEntitlementGrants(),
            RefundPolicy.KEEP_UNTIL_PERIOD_ENDS,
            clock);

    private MockMvc mvcWith(StoreTransactionVerifier verifier) {
        return mvcWith(verifier, payload -> {
            throw new StorePurchaseRejectedException(Reason.INVALID_TRANSACTION, "확인할 수 없는 서명이에요");
        });
    }

    private MockMvc mvcWith(StoreTransactionVerifier verifier, StoreNotificationVerifier notificationVerifier) {
        RecordStorePurchase record = new RecordStorePurchase(verifier, products, purchases, clock);
        HandleStoreNotification notifications = new HandleStoreNotification(
                notificationVerifier, notificationLog, record, purchases, subscriptions, clock);
        return MockMvcBuilders.standaloneSetup(new BillingController(
                        products,
                        record,
                        plans,
                        notifications,
                        new RosterLimits(20, 1240, 62),
                        new ShiftBatchLimit(62)))
                .setCustomArgumentResolvers(new FixedAccessToken(BUYER, NOW))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void listsTheProductsOnSaleWithoutPrices() throws Exception {
        mvcWith(signed -> null)
                .perform(get("/v1/billing/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(2))
                .andExpect(jsonPath("$.products[0].productId").value(Transactions.AD_FREE))
                .andExpect(jsonPath("$.products[0].grants").value("AD_FREE"))
                .andExpect(jsonPath("$.products[1].grants").value("PLUS"))
                .andExpect(jsonPath("$.products[0].price").doesNotExist());
    }

    @Test
    void answersWithThePlanTheTransactionTurnedOn() throws Exception {
        mvcWith(signed -> Transactions.monthly(BUYER, "t-1", NOW))
                .perform(post("/v1/billing/app-store/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"signedTransaction\":\"eyJ.fake.jws\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("plus"))
                .andExpect(jsonPath("$.source").value("SUBSCRIPTION"))
                .andExpect(jsonPath("$.adFree").value(true))
                .andExpect(jsonPath("$.purchasable").value(true))
                .andExpect(jsonPath("$.limits.monthlyInterpretations").value(300));
    }

    @Test
    void tellsTheAppWhenSomeoneElsesPurchaseIsBeingRestoredHere() throws Exception {
        mvcWith(signed -> Transactions.monthly(UUID.randomUUID(), "t-1", NOW))
                .perform(post("/v1/billing/app-store/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"signedTransaction\":\"eyJ.fake.jws\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OTHER_ACCOUNT"));
    }

    @Test
    void refusesATransactionAppleDidNotSign() throws Exception {
        mvcWith(signed -> {
                    throw new StorePurchaseRejectedException(Reason.INVALID_TRANSACTION, "확인할 수 없는 거래예요");
                })
                .perform(post("/v1/billing/app-store/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"signedTransaction\":\"forged\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSACTION"));
    }

    @Test
    void refusesAnEmptyBody() throws Exception {
        mvcWith(signed -> null)
                .perform(post("/v1/billing/app-store/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"signedTransaction\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    /** 반영했든 이미 받았든 200이다. Apple은 200이 아니면 같은 알림을 계속 다시 보낸다. */
    @Test
    void answersAppleWithOkWhetherAppliedOrAlreadySeen() throws Exception {
        VerifiedNotification renewal = new VerifiedNotification(
                "n-1",
                "DID_RENEW",
                null,
                StoreEnvironment.PRODUCTION,
                NOW,
                Transactions.monthly(BUYER, "t-2", NOW),
                null);
        MockMvc mvc = mvcWith(signed -> null, payload -> renewal);

        mvc.perform(post("/v1/billing/app-store/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"signedPayload\":\"eyJ.apple.jws\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("APPLIED"));
        mvc.perform(post("/v1/billing/app-store/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"signedPayload\":\"eyJ.apple.jws\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("DUPLICATE"));
    }

    @Test
    void refusesANotificationAppleDidNotSign() throws Exception {
        mvcWith(signed -> null)
                .perform(post("/v1/billing/app-store/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"signedPayload\":\"forged\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSACTION"));
    }
}
