package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;

import com.jaeychoi.omnime.app.api.controller.AuthController;
import com.jaeychoi.omnime.app.api.controller.AuthController.RefreshRequest;
import com.jaeychoi.omnime.app.api.controller.AuthController.SignInRequest;
import com.jaeychoi.omnime.app.api.controller.AuthController.SignUpRequest;
import com.jaeychoi.omnime.app.api.controller.AuthController.SignupRequiredResponse;
import com.jaeychoi.omnime.app.api.controller.AuthController.TokenResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Auth", description = "소셜 로그인과 토큰 발급")
@SecurityRequirements // 인증 없이 호출한다
public interface AuthApiSpec {

    @Operation(summary = "소셜 로그인", description = "기존 회원이면 토큰을, 계정이 없으면 가입 토큰을 돌려준다.")
    @ApiResponse(
            responseCode = "200",
            description = "기존 회원 로그인",
            content = @Content(schema = @Schema(implementation = TokenResponse.class)))
    @ApiResponse(
            responseCode = "202",
            description = "계정 없음. 온보딩을 거쳐 sign-up 으로 돌아온다",
            content = @Content(schema = @Schema(implementation = SignupRequiredResponse.class)))
    @ApiResponse(responseCode = "401", description = "id_token 검증 실패")
    ResponseEntity<?> signIn(SignInRequest request);

    @Operation(summary = "회원가입", description = "가입 토큰과 프로필 정보로 계정을 만들고 토큰 쌍을 발급한다.")
    @ApiResponse(responseCode = "201", description = "가입 성공")
    @ApiResponse(responseCode = "401", description = "가입 토큰이 유효하지 않음")
    @ApiResponse(responseCode = "409", description = "이미 같은 소셜 계정으로 가입됨")
    ResponseEntity<AuthController.TokenResponse> signUp(SignUpRequest request);

    @Operation(summary = "토큰 재발급", description = "리프레시 토큰을 회전시켜 새 액세스·리프레시 토큰 쌍을 발급한다.")
    @ApiResponse(responseCode = "200", description = "재발급 성공")
    @ApiResponse(responseCode = "401", description = "리프레시 토큰이 없거나 이미 사용되어 세션이 폐기됨")
    ResponseEntity<AuthController.TokenResponse> refresh(RefreshRequest request);

    @Operation(summary = "로그아웃", description = "리프레시 토큰이 속한 세션 계열을 통째로 폐기한다.")
    @ApiResponse(responseCode = "204", description = "로그아웃 성공")
    ResponseEntity<Void> signOut(RefreshRequest request);
}
