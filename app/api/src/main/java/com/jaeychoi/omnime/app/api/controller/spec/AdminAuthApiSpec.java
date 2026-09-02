package com.jaeychoi.omnime.app.api.controller.spec;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminAuthController.AdminSessionResponse;
import com.jaeychoi.omnime.app.api.controller.AdminAuthController.AdminSignInRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
@SecurityRequirements // 세션은 쿠키로 오간다
public interface AdminAuthApiSpec {

    @Operation(
            summary = "관리자 로그인",
            description =
                    """
                    성공하면 aud=admin 세션을 httpOnly 쿠키(omnime_admin_session)로 심는다.
                    토큰은 응답 본문에 실리지 않는다 — 콘솔 자바스크립트가 토큰을 들고 있지 않게 하려는 것이다.
                    리프레시 토큰은 없다. 만료되면 다시 로그인한다.
                    """)
    @ApiResponse(responseCode = "200", description = "로그인 성공. Set-Cookie로 세션이 심긴다")
    @ApiResponse(responseCode = "401", description = "이메일·비밀번호가 맞지 않거나 정지된 계정 — 이유를 구분해 알리지 않는다")
    ResponseEntity<AdminSessionResponse> signIn(AdminSignInRequest request, HttpServletRequest httpRequest);

    @Operation(summary = "관리자 로그아웃", description = "세션 쿠키를 걷는다. 쿠키가 httpOnly라 콘솔이 스스로 지울 수 없다.")
    @ApiResponse(responseCode = "204", description = "쿠키를 걷었다")
    ResponseEntity<Void> signOut();

    @Operation(
            summary = "현재 세션",
            description =
                    """
                    지금 누구로 로그인해 있는지. 세션 쿠키가 httpOnly라 콘솔은 새로고침 뒤에 자기가 누구인지도,
                    어떤 등급인지도 알 방법이 없다 — 물어보는 것이 유일한 길이다.
                    등급은 토큰이 아니라 다시 읽은 계정에서 온다. 강등·정지가 즉시 반영된다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "401", description = "세션 쿠키가 없거나 만료됨")
    @ApiResponse(responseCode = "403", description = "정지된 계정")
    AdminSessionResponse session(Jwt token);
}
