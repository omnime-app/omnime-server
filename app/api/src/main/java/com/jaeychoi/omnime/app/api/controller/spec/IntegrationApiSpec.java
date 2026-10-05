package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.IntegrationController.IntegrationOverviewResponse;
import com.jaeychoi.omnime.app.api.controller.IntegrationController.IntegrationProviderResponse;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Integration", description = "외부 서비스 연동 카탈로그·인증·연결 관리")
public interface IntegrationApiSpec {

    @Operation(
            summary = "연동 가능한 서비스 목록",
            description = "서버가 카탈로그를 소유한다. available이 false면 목록에는 보이되 아직 연결할 수 없다."
                    + " 클라이언트는 모르는 key를 준비 중으로 그린다."
                    + " requirementNotice는 고르기 전 목록 행에 붙는 한 줄 제약이고,"
                    + " consentNotice는 고른 뒤 보여 주는 설명이다. 둘 다 비어 있을 수 있다."
                    + " kind를 주지 않으면 MESSENGER만 온다 — 캘린더가 카탈로그에 들어오기 전에 배포된 앱이"
                    + " 파라미터 없이 이 목록을 연동하기 화면에 그리고 있어, 전부 돌려주면 캘린더 행이 거기 끼어든다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "알 수 없는 kind")
    List<IntegrationProviderResponse> providers(IntegrationProviderKind kind);

    @Operation(
            summary = "설정 › 연동",
            description = "내가 연동한 것만 — 내가 모임장인 진행 중·삭제 대기 모임별로 묶는다. 연동이 없는 모임도 칸이 온다."
                    + " 멤버로만 있는 모임의 연동은 오지 않는다(그 모임 화면 GET /v1/teams/{teamId}/integrations에서 본다)."
                    + " usage.used/limit은 내가 모임장인 모임들에 붙인 연동의 합계(무료 2개), roomsPerIntegration은 연동 하나가 고를 수 있는 방 수다."
                    + " 상태는 조회 시점으로 계산한다. NEEDS_RECONSENT면 다시 연결해야 한다. 삭제 대기 모임의 연동은 paused=true다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    IntegrationOverviewResponse overview(Jwt accessToken);

    @Operation(
            summary = "OAuth 콜백 처리",
            description = "제공자가 브라우저를 이 주소로 되돌린다. 로그인 토큰이 없는 요청이므로 주인은 state로 되찾는다."
                    + " state를 한 번만 쓰고 code를 client secret과 함께 토큰으로 교환한 뒤,"
                    + " 제공자의 계정 API로 연동 계정을 확인하고 토큰을 암호화해 저장한다."
                    + " 시작할 때 적어 둔 모임에, 모임장·진행 중인지 잠금 안에서 다시 확인하고 붙인다(같은 모임에 같은 계정이면 토큰만 새로)."
                    + " 결과와 무관하게 앱 스킴으로 302를 보낸다 — 사용자를 브라우저에 남겨두지 않는다.")
    @ApiResponse(
            responseCode = "302",
            description = "앱으로 복귀. status=connected|denied|failed."
                    + " connected에는 방금 만들어진 연동의 connectionId와 붙은 모임의 teamId가 함께 실린다 —"
                    + " 한 제공자에 계정을 여러 개 붙일 수 있어 앱이 제공자만으로는 어느 연동인지 알 수 없다."
                    + " failed에는 원인을 좁힐 수 있으면 reason이 실린다. 붙일 수 있는 연동 수를 넘었으면 reason=INTEGRATION_LIMIT,"
                    + " 로그인하는 사이 모임장이 아니게 됐으면 TEAM_OWNER_ONLY, 모임이 끝났으면 TEAM_ENDED.")
    ResponseEntity<Void> completeAuthorization(String providerKey, String code, String state, String error);
}
