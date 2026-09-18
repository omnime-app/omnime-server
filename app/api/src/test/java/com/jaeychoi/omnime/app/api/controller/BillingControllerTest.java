package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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
import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;
import com.jaeychoi.omnime.domain.billing.purchase.InMemoryStorePurchases;
import com.jaeychoi.omnime.domain.billing.purchase.ProductCatalog;
import com.jaeychoi.omnime.domain.billing.purchase.RecordStorePurchase;
import com.jaeychoi.omnime.domain.billing.purchase.RefundPolicy;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRejectedException.Reason;
import com.jaeychoi.omnime.domain.billing.purchase.StoreTransactionVerifier;
import com.jaeychoi.omnime.domain.billing.purchase.Transactions;

/** 구매를 받는 자리의 계약. 앱은 응답의 요금제로 곧바로 화면을 바꾸고, 실패는 {@code code}로 가른다. */
class BillingControllerTest {

    private static final UUID BUYER = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-19T00:00:00Z");

    private final InMemoryStorePurchases purchases = new InMemoryStorePurchases();
    private final ProductCatalog products = new ProductCatalog(
            Map.of(Transactions.MONTHLY, Entitlement.PLUS, Transactions.AD_FREE, Entitlement.AD_FREE));
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ResolveUserPlan plans = new ResolveUserPlan(
            new PlanCatalog(Map.of(
                    PlanId.FREE, new PlanLimits(30, 1, 3, 30, 1000, false),
                    PlanId.PLUS, new PlanLimits(300, 3, 20, 180, 5000, true))),
            purchases,
            RefundPolicy.KEEP_UNTIL_PERIOD_ENDS,
            clock);

    private MockMvc mvcWith(StoreTransactionVerifier verifier) {
        return MockMvcBuilders.standaloneSetup(new BillingController(
                        products, new RecordStorePurchase(verifier, products, purchases, clock), plans))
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
}
