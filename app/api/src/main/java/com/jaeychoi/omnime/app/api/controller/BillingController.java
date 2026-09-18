package com.jaeychoi.omnime.app.api.controller;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.BillingApiSpec;
import com.jaeychoi.omnime.domain.billing.ResolveUserPlan;
import com.jaeychoi.omnime.domain.billing.purchase.ProductCatalog;
import com.jaeychoi.omnime.domain.billing.purchase.RecordStorePurchase;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/billing")
public class BillingController implements BillingApiSpec {

    private final ProductCatalog productCatalog;
    private final RecordStorePurchase recordStorePurchase;
    private final ResolveUserPlan resolveUserPlan;

    /**
     * 파는 상품 ID와 각각이 켜 주는 것. <b>가격은 싣지 않는다</b> — 나라마다 다른 값을 App Store가 들고 있고,
     * 앱은 이 ID로 StoreKit에 가격과 무료 체험 자격을 묻는다.
     */
    @Override
    @GetMapping("/products")
    public ProductsResponse products() {
        return new ProductsResponse(productCatalog.products().entrySet().stream()
                .map(product ->
                        new ProductResponse(product.getKey(), product.getValue().name()))
                .sorted((a, b) -> a.productId().compareTo(b.productId()))
                .toList());
    }

    /**
     * 앱이 구매·복원 직후 StoreKit 2가 준 서명된 거래(JWS)를 보낸다. 서버가 Apple 서명을 검증해 받아 두고,
     * 그 결과 요금제를 돌려준다. 같은 거래를 여러 번 보내도 한 번만 반영된다.
     *
     * <p>앱은 <b>이 응답을 받은 뒤에</b> 거래를 끝낸다({@code finish()}). 여기서 실패하면 끝내지 않은 거래가
     * 남아 다음에 다시 온다 — 돈만 나가고 권한이 없는 상태가 남지 않게 하는 장치다.
     */
    @Override
    @PostMapping("/app-store/transactions")
    public PlanResponse recordAppStoreTransaction(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody AppStoreTransactionRequest request) {
        var userId = AuthenticatedUserId.of(accessToken);
        recordStorePurchase.record(userId, request.signedTransaction());
        return PlanResponse.from(resolveUserPlan.of(userId), productCatalog.purchasable());
    }

    public record AppStoreTransactionRequest(@NotBlank String signedTransaction) {}

    public record ProductsResponse(List<ProductResponse> products) {}

    /** @param grants {@code PLUS} 또는 {@code AD_FREE} */
    public record ProductResponse(String productId, String grants) {}
}
