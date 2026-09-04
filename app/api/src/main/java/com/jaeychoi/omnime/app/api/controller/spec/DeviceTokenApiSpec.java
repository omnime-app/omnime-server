package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.DeviceTokenController.RegisterDeviceTokenRequest;
import com.jaeychoi.omnime.app.api.controller.DeviceTokenController.UnregisterDeviceTokenRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "DeviceTokens", description = "푸시 알림을 받을 기기 등록·해제")
public interface DeviceTokenApiSpec {

    @Operation(
            summary = "기기 푸시 토큰 등록",
            description = "기기가 받은 푸시 토큰을 등록한다. 같은 기기가 다시 등록해도 행은 하나이고, 다른 계정이 등록하면 그 기기의 수신자가 바뀐다."
                    + " environment를 비우면 서버 설정의 기본 환경(개발 빌드는 SANDBOX)을 쓴다.")
    @ApiResponse(responseCode = "204", description = "등록 성공")
    @ApiResponse(responseCode = "404", description = "그런 회원이 없다. 탈퇴한 회원도 여기로 온다")
    ResponseEntity<Void> register(Jwt accessToken, RegisterDeviceTokenRequest request);

    @Operation(
            summary = "기기 푸시 토큰 해제",
            description = "로그아웃하는 기기가 자기 토큰을 놓는다. 놓지 않으면 그 기기에 다음으로 로그인한 사람이 앞사람의 알림을 받는다."
                    + " 토큰이 URL에 남지 않도록 본문으로 받는다. 없는 토큰을 해제해도 성공이다.")
    @ApiResponse(responseCode = "204", description = "해제 성공")
    ResponseEntity<Void> unregister(Jwt accessToken, UnregisterDeviceTokenRequest request);
}
