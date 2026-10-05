package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.IntegrationController.AuthorizationResponse;
import com.jaeychoi.omnime.app.api.controller.TeamIntegrationController.ChangeIntegrationRequest;
import com.jaeychoi.omnime.app.api.controller.TeamIntegrationController.IntegrationRoomResponse;
import com.jaeychoi.omnime.app.api.controller.TeamIntegrationController.RoomSelectionRequest;
import com.jaeychoi.omnime.app.api.controller.TeamIntegrationController.TeamIntegrationsResponse;
import com.jaeychoi.omnime.app.api.controller.TeamIntegrationResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "TeamIntegration", description = "모임에 붙은 메신저 연동 — 모임장이 관리하고 멤버는 본다")
public interface TeamIntegrationApiSpec {

    @Operation(
            summary = "이 모임의 연동",
            description = "멤버 누구나 본다(무엇을 읽고 있는지 모임이 알아야 한다). 멤버에게는 automationMode가 비어 있다."
                    + " 끝난 모임은 연동이 해제돼 빈 목록이다. 삭제 대기 모임은 모임장만 보고 paused=true다(대화를 읽지 않는다).")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임. code=TEAM_NOT_FOUND")
    TeamIntegrationsResponse list(Jwt accessToken, UUID teamId);

    @Operation(
            summary = "모임에 붙일 연동의 OAuth 인증 시작",
            description = "모임장만, 진행 중인 모임에만. 서버가 state를 만들어 사용자·모임과 함께 저장하고 authorize URL을 준다."
                    + " 콜백은 GET /v1/integrations/{providerKey}/callback 그대로이고 성공하면 앱 복귀 주소에 connectionId·teamId가 실린다."
                    + " 연동 수는 내가 모임장인 모임들을 합쳐 센다(무료 2개). 넘으면 인가 창을 열기 전에 402로 막는다."
                    + " 이 모임에 이 제공자의 재동의가 필요한 연동이 있으면 재연결일 수 있어 통과시키고 판정을 콜백에 맡긴다.")
    @ApiResponse(responseCode = "200", description = "시작 성공")
    @ApiResponse(responseCode = "400", description = "메신저가 아닌 provider")
    @ApiResponse(responseCode = "402", description = "연동 수를 채웠다. code=INTEGRATION_LIMIT")
    @ApiResponse(responseCode = "403", description = "모임장이 아니다. code=TEAM_OWNER_ONLY")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임(TEAM_NOT_FOUND) 또는 카탈로그에 없는 provider")
    @ApiResponse(responseCode = "409", description = "아직 연결할 수 없는 provider")
    @ApiResponse(responseCode = "410", description = "진행 중이 아닌 모임. code=TEAM_ENDED")
    AuthorizationResponse startAuthorization(Jwt accessToken, UUID teamId, String providerKey);

    @Operation(
            summary = "반영 방식 바꾸기",
            description = "모임장만. AUTOMATIC이면 연동한 사람의 최소 신뢰도를 넘은 새 일정을 모임 일정으로 바로 만들고(만든 사람 = 연동한 모임장,"
                    + " 함께할 멤버 = 모든 멤버) 참여를 요청한다. 애매한 일정은 AI가 찾은 일정에 남는다. MANUAL은 전부 AI가 찾은 일정에 올린다.")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    @ApiResponse(responseCode = "403", description = "모임장이 아니다. code=TEAM_OWNER_ONLY")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임이거나 이 모임의 연동이 아니다")
    TeamIntegrationResponse change(Jwt accessToken, UUID teamId, UUID id, ChangeIntegrationRequest request);

    @Operation(summary = "액세스 토큰 갱신", description = "모임장만. 리프레시 토큰이 거절되면 NEEDS_RECONSENT로 남기고 409를 준다.")
    @ApiResponse(responseCode = "200", description = "갱신 성공 또는 이미 신선함")
    @ApiResponse(responseCode = "403", description = "모임장이 아니다. code=TEAM_OWNER_ONLY")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임이거나 이 모임의 연동이 아니다")
    @ApiResponse(responseCode = "409", description = "다시 연결해야 한다")
    @ApiResponse(responseCode = "502", description = "제공자와 통신하지 못했다")
    TeamIntegrationResponse refresh(Jwt accessToken, UUID teamId, UUID id);

    @Operation(
            summary = "연동 해제",
            description = "모임장만. 제공자 쪽 구독을 풀고 토큰을 폐기한 뒤 연동을 지운다(고른 방·받은 메시지 포함). 폐기가 실패해도 삭제는 진행한다."
                    + " 이미 만들어진 모임 일정과 올라온 AI가 찾은 일정은 남는다. 해제하면 연동 수에서 빠진다.")
    @ApiResponse(responseCode = "204", description = "해제 성공")
    @ApiResponse(responseCode = "403", description = "모임장이 아니다. code=TEAM_OWNER_ONLY")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임이거나 이 모임의 연동이 아니다")
    ResponseEntity<Void> disconnect(Jwt accessToken, UUID teamId, UUID id);

    @Operation(summary = "고른 대화방", description = "멤버 누구나. 우리 저장소만 읽는다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임이거나 이 모임의 연동이 아니다")
    List<IntegrationRoomResponse> rooms(Jwt accessToken, UUID teamId, UUID id);

    @Operation(summary = "연동 계정이 참여 중인 대화방 전체", description = "모임장만. 제공자에게 물어 온다. 이미 고른 방은 selected로 표시된다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "모임장이 아니다. code=TEAM_OWNER_ONLY")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임이거나 이 모임의 연동이 아니다")
    @ApiResponse(responseCode = "409", description = "제공자가 토큰을 거절했다. 다시 연결해야 한다")
    @ApiResponse(responseCode = "502", description = "제공자와 통신하지 못했다")
    List<IntegrationRoomResponse> availableRooms(Jwt accessToken, UUID teamId, UUID id);

    @Operation(
            summary = "대화방 선택 저장",
            description = "모임장만. 고른 방 전체를 받아 통째로 갈아 끼운다. 빈 배열은 아무것도 고르지 않았다는 뜻이다(구독도 지운다)."
                    + " 이름은 제공자 목록에서 가져오고 제공자가 주지 않은 id는 무시한다."
                    + " 연동 하나가 고를 수 있는 방 수는 연동한 사람의 요금제다(무료 2개). 넘으면 제공자에게 묻기 전에 402로 막는다.")
    @ApiResponse(responseCode = "200", description = "저장 성공")
    @ApiResponse(responseCode = "402", description = "고를 수 있는 방 수를 넘었다. code=INTEGRATION_ROOM_LIMIT")
    @ApiResponse(responseCode = "403", description = "모임장이 아니다. code=TEAM_OWNER_ONLY")
    @ApiResponse(responseCode = "404", description = "보이지 않는 모임이거나 이 모임의 연동이 아니다")
    @ApiResponse(responseCode = "409", description = "제공자가 토큰을 거절했다. 다시 연결해야 한다")
    @ApiResponse(responseCode = "502", description = "제공자가 목록을 주지 못했다")
    List<IntegrationRoomResponse> replaceRooms(Jwt accessToken, UUID teamId, UUID id, RoomSelectionRequest request);
}
