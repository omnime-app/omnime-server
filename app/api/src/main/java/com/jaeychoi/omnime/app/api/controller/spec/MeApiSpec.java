package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.MeController.ChangeNicknameRequest;
import com.jaeychoi.omnime.app.api.controller.MeController.MeResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Me", description = "내 계정 프로필 조회·수정·탈퇴")
public interface MeApiSpec {

    @Operation(summary = "내 프로필 조회", description = "액세스 토큰의 사용자 id로 프로필과 연결된 소셜 계정을 조회한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    MeResponse me(Jwt accessToken);

    @Operation(summary = "닉네임 변경", description = "내 닉네임을 바꾼다.")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    MeResponse changeNickname(Jwt accessToken, ChangeNicknameRequest request);

    @Operation(summary = "회원 탈퇴", description = "계정과 그 계정의 모든 리프레시 토큰(로그인 세션)을 함께 폐기한다.")
    @ApiResponse(responseCode = "204", description = "탈퇴 성공")
    ResponseEntity<Void> withdraw(Jwt accessToken);
}
