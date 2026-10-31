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
import com.jaeychoi.omnime.domain.billing.notification.HandleStoreNotification;
import com.jaeychoi.omnime.domain.billing.purchase.ProductCatalog;
import com.jaeychoi.omnime.domain.billing.purchase.RecordStorePurchase;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/billing")
public class BillingController implements BillingApiSpec {

    private final ProductCatalog productCatalog;
    private final RecordStorePurchase recordStorePurchase;
    private final ResolveUserPlan resolveUserPlan;
    private final HandleStoreNotification handleStoreNotification;
    private final RosterLimits rosterLimits;
    private final ShiftBatchLimit shiftBatchLimit;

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
        return PlanResponse.from(
                resolveUserPlan.of(userId), productCatalog.purchasable(), rosterLimits, shiftBatchLimit);
    }

    /**
     * App Store Server Notifications V2. <b>로그인 없이 열려 있다</b> — Apple은 우리 토큰을 갖고 오지 않는다. 대신
     * 본문 전체가 Apple 인증서로 서명돼 있고, 서명을 검증하지 못하면 아무것도 반영하지 않는다(422).
     *
     * <p>반영했든, 이미 받은 알림이든, 아직 누구의 것인지 모르든 200으로 답한다 — Apple은 200이 아니면 같은
     * 알림을 계속 다시 보내는데, 다시 보내도 결과가 같다.
     */
    @Override
    @PostMapping("/app-store/notifications")
    public NotificationResponse receiveAppStoreNotification(@Valid @RequestBody AppStoreNotificationRequest request) {
        return new NotificationResponse(
                handleStoreNotification.handle(request.signedPayload()).name());
    }

    public record AppStoreTransactionRequest(@NotBlank String signedTransaction) {}

    /** Apple이 보내는 본문 그대로다. */
    public record AppStoreNotificationRequest(@NotBlank String signedPayload) {}

    /** @param outcome {@code APPLIED} / {@code DUPLICATE} / {@code UNOWNED} / {@code REJECTED} — 운영 확인용 */
    public record NotificationResponse(String outcome) {}

    public record ProductsResponse(List<ProductResponse> products) {}

    /** @param grants {@code PLUS} 또는 {@code AD_FREE} */
    public record ProductResponse(String productId, String grants) {}
}
