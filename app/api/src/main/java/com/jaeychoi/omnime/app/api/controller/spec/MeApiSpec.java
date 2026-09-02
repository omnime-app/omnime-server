package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.MeController.ChangeNicknameRequest;
import com.jaeychoi.omnime.app.api.controller.MeController.MeResponse;
import com.jaeychoi.omnime.app.api.controller.MeController.UsageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Me", description = "내 계정 프로필 조회·수정·탈퇴")
public interface MeApiSpec {

    @Operation(summary = "내 프로필 조회", description = "액세스 토큰의 사용자 id로 프로필과 연결된 소셜 계정을 조회한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    MeResponse me(Jwt accessToken);

    @Operation(
            summary = "내 사용량 조회",
            description = "이번 달 AI 일정 변환 사용량과 지금 붙어 있는 연동 수를 함께 준다."
                    + " 해석 상한은 달마다 초기화되므로 초기화 시각을 함께 주고, 연동 상한은 지금 이 순간의 상태라 초기화가 없다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    UsageResponse usage(Jwt accessToken);

    @Operation(
            summary = "닉네임 변경",
            description =
                    "내 닉네임을 바꾼다. 닉네임은 사용자 사이에서 유일하며 대소문자와 유니코드 정규화 차이를 무시하고 비교한다." + " 지금 쓰는 자기 닉네임으로 바꾸는 것은 충돌이 아니다.")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    @ApiResponse(responseCode = "409", description = "다른 사용자가 이미 쓰는 닉네임")
    MeResponse changeNickname(Jwt accessToken, ChangeNicknameRequest request);

    @Operation(summary = "회원 탈퇴", description = "계정과 그 계정의 모든 리프레시 토큰(로그인 세션)을 함께 폐기한다.")
    @ApiResponse(responseCode = "204", description = "탈퇴 성공")
    ResponseEntity<Void> withdraw(Jwt accessToken);
}
