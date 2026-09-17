package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;

import com.jaeychoi.omnime.app.api.controller.AuthController;
import com.jaeychoi.omnime.app.api.controller.AuthController.RefreshRequest;
import com.jaeychoi.omnime.app.api.controller.AuthController.RestoreRequest;
import com.jaeychoi.omnime.app.api.controller.AuthController.SignInRequest;
import com.jaeychoi.omnime.app.api.controller.AuthController.SignInResponse;
import com.jaeychoi.omnime.app.api.controller.AuthController.SignUpRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Auth", description = "소셜 로그인과 토큰 발급")
@SecurityRequirements // 인증 없이 호출한다
public interface AuthApiSpec {

    @Operation(
            summary = "소셜 로그인",
            description = "기존 회원이면 토큰을, 계정이 없으면 가입 토큰을, 탈퇴 후 30일 유예 중인 계정이면 복구 토큰과 "
                    + "복구 기한을 돌려준다. 모두 200이고 result 필드로 구분한다. 유예 중인 소셜 계정으로는 새로 가입할 수 없다.")
    @ApiResponse(
            responseCode = "200",
            description = "로그인 성공(SIGNED_IN), 가입 필요(SIGNUP_REQUIRED), 복구 가능(RESTORE_AVAILABLE)")
    @ApiResponse(responseCode = "401", description = "id_token 검증 실패")
    SignInResponse signIn(SignInRequest request);

    @Operation(summary = "회원가입", description = "가입 토큰과 프로필 정보로 계정을 만들고 토큰 쌍을 발급한다.")
    @ApiResponse(responseCode = "201", description = "가입 성공")
    @ApiResponse(responseCode = "401", description = "가입 토큰이 유효하지 않음")
    @ApiResponse(responseCode = "409", description = "이미 같은 소셜 계정으로 가입됨")
    ResponseEntity<AuthController.TokenResponse> signUp(SignUpRequest request);

    @Operation(
            summary = "탈퇴 계정 복구",
            description = "로그인이 돌려준 복구 토큰으로 탈퇴 후 30일 유예 중인 계정을 되살리고 토큰 쌍을 발급한다. " + "연동은 탈퇴 때 끊겼으므로 다시 연결해야 한다.")
    @ApiResponse(responseCode = "200", description = "복구 성공")
    @ApiResponse(responseCode = "401", description = "복구 토큰이 유효하지 않거나 유예 기간이 끝남")
    ResponseEntity<AuthController.TokenResponse> restore(RestoreRequest request);

    @Operation(summary = "토큰 재발급", description = "리프레시 토큰을 회전시켜 새 액세스·리프레시 토큰 쌍을 발급한다.")
    @ApiResponse(responseCode = "200", description = "재발급 성공")
    @ApiResponse(responseCode = "401", description = "리프레시 토큰이 없거나 이미 사용되어 세션이 폐기됨, 또는 탈퇴한 계정")
    ResponseEntity<AuthController.TokenResponse> refresh(RefreshRequest request);

    @Operation(summary = "로그아웃", description = "리프레시 토큰이 속한 세션 계열을 통째로 폐기한다.")
    @ApiResponse(responseCode = "204", description = "로그아웃 성공")
    ResponseEntity<Void> signOut(RefreshRequest request);
}
