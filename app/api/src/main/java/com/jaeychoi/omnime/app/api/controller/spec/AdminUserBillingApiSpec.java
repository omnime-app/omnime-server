package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminUserBillingController.AdminUserBillingResponse;
import com.jaeychoi.omnime.app.api.controller.AdminUserBillingController.GrantRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminUserBillingApiSpec {

    @Operation(
            summary = "회원 결제",
            description =
                    """
                    지금 요금제(plan/source/expiresAt/adFree)와 거래(최근 것부터), 구독 상태(해지 예정·결제 실패 유예),
                    관리자가 준 권한, Apple 서버 알림 최근 50건. 결제 문의에 답하는 데 쓴다.
                    환불은 여기서 하지 않는다 — Apple이 받고 Apple이 정하며, 결과는 알림으로 와서 반영된다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    AdminUserBillingResponse overview(Jwt admin, UUID id);

    @Operation(
            summary = "권한 주기",
            description =
                    """
                    기한을 정해 PLUS 또는 AD_FREE를 준다(지금부터 endsAt까지, 1년 안). 이유는 필수다.
                    **감사 로그(GRANT_ENTITLEMENT)를 남긴다.** OPERATOR 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "준 뒤의 회원 결제")
    @ApiResponse(responseCode = "400", description = "끝나는 때·이유·종류가 맞지 않음")
    @ApiResponse(responseCode = "403", description = "등급이 모자람")
    @ApiResponse(responseCode = "404", description = "없거나 탈퇴한 회원")
    AdminUserBillingResponse grant(Jwt admin, UUID id, GrantRequest request, HttpServletRequest http);

    @Operation(
            summary = "권한 거두기",
            description = "관리자가 준 권한을 거둔다. **감사 로그(REVOKE_ENTITLEMENT)를 남긴다.** OPERATOR 이상."
                    + " 구매로 생긴 권한은 거둘 수 없다 — Apple이 환불해야 한다.")
    @ApiResponse(responseCode = "200", description = "거둔 뒤의 회원 결제")
    @ApiResponse(responseCode = "404", description = "그 회원에게 거둘 그런 권한이 없음")
    AdminUserBillingResponse revoke(Jwt admin, UUID id, UUID grantId, HttpServletRequest http);
}
