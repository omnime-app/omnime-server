package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.BillingController.AppStoreNotificationRequest;
import com.jaeychoi.omnime.app.api.controller.BillingController.AppStoreTransactionRequest;
import com.jaeychoi.omnime.app.api.controller.BillingController.NotificationResponse;
import com.jaeychoi.omnime.app.api.controller.BillingController.ProductsResponse;
import com.jaeychoi.omnime.app.api.controller.PlanResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Billing", description = "결제 — App Store 인앱 결제로 산 구독·광고 제거")
public interface BillingApiSpec {

    @Operation(
            summary = "파는 상품",
            description = "상품 ID와 각각이 켜 주는 것(PLUS/AD_FREE). 가격은 없다 — 앱이 StoreKit에서 받는다." + " 비어 있으면 파는 것이 없다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    ProductsResponse products();

    @Operation(
            summary = "App Store 거래 등록",
            description = "구매·복원 직후 StoreKit 2의 서명된 거래(Transaction.jwsRepresentation)를 보낸다."
                    + " 서버가 Apple 서명을 검증해 받아 두고 결과 요금제를 돌려준다. 같은 거래는 여러 번 보내도 한 번만 반영된다."
                    + " 앱은 이 응답을 받은 뒤에 거래를 끝낸다(finish).")
    @ApiResponse(responseCode = "200", description = "등록 성공 — 새 요금제")
    @ApiResponse(responseCode = "409", description = "OTHER_ACCOUNT — 다른 Omnime 계정이 산 것")
    @ApiResponse(
            responseCode = "422",
            description = "INVALID_TRANSACTION(서명·앱이 맞지 않음) / FAMILY_SHARED(가족 공유) / UNKNOWN_PRODUCT(파는 상품 아님)")
    PlanResponse recordAppStoreTransaction(Jwt accessToken, AppStoreTransactionRequest request);

    @Operation(
            summary = "App Store 서버 알림",
            description = "Apple이 보내는 App Store Server Notifications V2. 로그인 없이 받는다 — 본문이 Apple 인증서로 서명돼 있다."
                    + " 갱신·만료·환불·결제 실패 유예·해지 예정이 여기로 온다. 같은 알림은 한 번만 반영한다."
                    + " 앱은 이 경로를 부르지 않는다.")
    @ApiResponse(responseCode = "200", description = "받음 — outcome: APPLIED/DUPLICATE/UNOWNED/REJECTED")
    @ApiResponse(responseCode = "422", description = "INVALID_TRANSACTION — Apple 서명이 아니다")
    NotificationResponse receiveAppStoreNotification(AppStoreNotificationRequest request);
}
