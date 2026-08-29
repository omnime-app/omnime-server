package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.IntegrationController.AuthorizationResponse;
import com.jaeychoi.omnime.app.api.controller.IntegrationController.IntegrationConnectionResponse;
import com.jaeychoi.omnime.app.api.controller.IntegrationController.IntegrationProviderResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Integration", description = "외부 서비스 연동 카탈로그·인증·연결 관리")
public interface IntegrationApiSpec {

    @Operation(
            summary = "연동 가능한 서비스 목록",
            description = "서버가 카탈로그를 소유한다. available이 false면 목록에는 보이되 아직 연결할 수 없다." + " 클라이언트는 모르는 key를 준비 중으로 그린다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<IntegrationProviderResponse> providers();

    @Operation(summary = "내 연동 목록", description = "상태는 조회 시점으로 계산한다. NEEDS_RECONSENT면 다시 연결해야 한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<IntegrationConnectionResponse> connections(Jwt accessToken);

    @Operation(
            summary = "OAuth 인증 시작",
            description = "서버가 state와 PKCE 검증자를 만들어 저장하고 authorize URL을 조립해 준다."
                    + " 앱은 이 주소를 ASWebAuthenticationSession으로 연다. client secret은 앱에 내려가지 않는다.")
    @ApiResponse(responseCode = "200", description = "시작 성공")
    @ApiResponse(responseCode = "404", description = "카탈로그에 없는 provider")
    @ApiResponse(responseCode = "409", description = "아직 연결할 수 없는 provider")
    AuthorizationResponse startAuthorization(Jwt accessToken, String providerKey);

    @Operation(
            summary = "OAuth 콜백 처리",
            description = "제공자가 브라우저를 이 주소로 되돌린다. 로그인 토큰이 없는 요청이므로 주인은 state로 되찾는다."
                    + " state를 한 번만 쓰고 code를 client secret과 함께 토큰으로 교환한 뒤,"
                    + " 제공자의 계정 API로 연동 계정을 확인하고 토큰을 암호화해 저장한다."
                    + " 결과와 무관하게 앱 스킴으로 302를 보낸다 — 사용자를 브라우저에 남겨두지 않는다.")
    @ApiResponse(responseCode = "302", description = "앱으로 복귀. status=connected|denied|failed")
    ResponseEntity<Void> completeAuthorization(String providerKey, String code, String state, String error);

    @Operation(
            summary = "액세스 토큰 갱신",
            description =
                    "만료가 가까우면 갱신하고 리프레시 토큰도 응답에 온 값으로 바꿔 끼운다." + " 리프레시 토큰이 거절되면 연동을 NEEDS_RECONSENT로 남기고 409를 준다.")
    @ApiResponse(responseCode = "200", description = "갱신 성공 또는 이미 신선함")
    @ApiResponse(responseCode = "409", description = "다시 연결해야 한다")
    @ApiResponse(responseCode = "502", description = "제공자와 통신하지 못했다")
    IntegrationConnectionResponse refresh(Jwt accessToken, UUID id);

    @Operation(summary = "연동 해제", description = "제공자 쪽 토큰을 폐기하고 저장된 연동을 지운다. 폐기가 실패해도 삭제는 진행한다.")
    @ApiResponse(responseCode = "204", description = "해제 성공")
    @ApiResponse(responseCode = "404", description = "없는 연동")
    ResponseEntity<Void> disconnect(Jwt accessToken, UUID id);
}
