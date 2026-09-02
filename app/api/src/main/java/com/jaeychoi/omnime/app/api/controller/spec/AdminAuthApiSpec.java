package com.jaeychoi.omnime.app.api.controller.spec;

import jakarta.servlet.http.HttpServletRequest;

import com.jaeychoi.omnime.app.api.controller.AdminAuthController.AdminSignInRequest;
import com.jaeychoi.omnime.app.api.controller.AdminAuthController.AdminTokenResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
@SecurityRequirements // 로그인 자리에는 토큰이 실릴 수 없다
public interface AdminAuthApiSpec {

    @Operation(summary = "관리자 로그인", description = "성공하면 aud=admin 액세스 토큰을 돌려준다. 리프레시 토큰은 발급하지 않는다.")
    @ApiResponse(responseCode = "200", description = "로그인 성공")
    @ApiResponse(responseCode = "401", description = "이메일·비밀번호가 맞지 않거나 정지된 계정 — 이유를 구분해 알리지 않는다")
    AdminTokenResponse signIn(AdminSignInRequest request, HttpServletRequest httpRequest);
}
