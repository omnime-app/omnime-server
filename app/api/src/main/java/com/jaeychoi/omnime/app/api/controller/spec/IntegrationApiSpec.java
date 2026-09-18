package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.IntegrationController.AuthorizationResponse;
import com.jaeychoi.omnime.app.api.controller.IntegrationController.IntegrationConnectionResponse;
import com.jaeychoi.omnime.app.api.controller.IntegrationController.IntegrationProviderResponse;
import com.jaeychoi.omnime.app.api.controller.IntegrationController.IntegrationRoomResponse;
import com.jaeychoi.omnime.app.api.controller.IntegrationController.RoomSelectionRequest;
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

    @Operation(summary = "내 연동 목록", description = "상태는 조회 시점으로 계산한다. NEEDS_RECONSENT면 다시 연결해야 한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<IntegrationConnectionResponse> connections(Jwt accessToken);

    @Operation(
            summary = "OAuth 인증 시작",
            description = "서버가 state를 만들어 저장하고 authorize URL을 조립해 준다."
                    + " 앱은 이 주소를 ASWebAuthenticationSession으로 연다. client secret은 앱에 내려가지 않는다."
                    + " 붙일 수 있는 연동 수를 이미 채웠으면 인가 창을 열기 전에 402로 막는다."
                    + " 이 제공자에 재동의가 필요한 연동이 있으면 재연결일 수 있어 통과시키고 판정을 콜백에 맡긴다.")
    @ApiResponse(responseCode = "200", description = "시작 성공")
    @ApiResponse(responseCode = "402", description = "붙일 수 있는 연동 수를 채웠다. code=INTEGRATION_LIMIT")
    @ApiResponse(responseCode = "404", description = "카탈로그에 없는 provider")
    @ApiResponse(responseCode = "409", description = "아직 연결할 수 없는 provider")
    AuthorizationResponse startAuthorization(Jwt accessToken, String providerKey);

    @Operation(
            summary = "OAuth 콜백 처리",
            description = "제공자가 브라우저를 이 주소로 되돌린다. 로그인 토큰이 없는 요청이므로 주인은 state로 되찾는다."
                    + " state를 한 번만 쓰고 code를 client secret과 함께 토큰으로 교환한 뒤,"
                    + " 제공자의 계정 API로 연동 계정을 확인하고 토큰을 암호화해 저장한다."
                    + " 결과와 무관하게 앱 스킴으로 302를 보낸다 — 사용자를 브라우저에 남겨두지 않는다.")
    @ApiResponse(
            responseCode = "302",
            description = "앱으로 복귀. status=connected|denied|failed."
                    + " connected에는 방금 만들어진 연동의 connectionId가 함께 실린다 —"
                    + " 한 제공자에 계정을 여러 개 붙일 수 있어 앱이 제공자만으로는 어느 연동인지 알 수 없다."
                    + " failed에는 원인을 좁힐 수 있으면 reason이 실린다. 붙일 수 있는 연동 수를 넘었으면 reason=INTEGRATION_LIMIT.")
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

    @Operation(summary = "고른 대화방", description = "우리 저장소만 읽는다. 외부를 부르지 않으므로 빠르다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없는 연동")
    List<IntegrationRoomResponse> rooms(Jwt accessToken, UUID id);

    @Operation(summary = "연동 계정이 참여 중인 대화방 전체", description = "제공자에게 물어 온다. 외부 호출이라 느릴 수 있다. 이미 고른 방은 selected로 표시된다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없는 연동")
    @ApiResponse(responseCode = "409", description = "제공자가 토큰을 거절했다. 다시 연결해야 한다")
    @ApiResponse(responseCode = "502", description = "제공자와 통신하지 못했다")
    List<IntegrationRoomResponse> availableRooms(Jwt accessToken, UUID id);

    @Operation(
            summary = "대화방 선택 저장",
            description = "고른 방 전체를 받아 통째로 갈아 끼운다. 추가·삭제를 따로 받으면 클라이언트가 순서를 틀렸을 때"
                    + " 서버 상태가 화면과 어긋난다. 빈 배열은 아무것도 고르지 않았다는 뜻이다."
                    + " 이름은 요청이 아니라 제공자 목록에서 가져오고, 제공자가 주지 않은 id는 무시한다."
                    + " 응답은 저장 결과가 반영된 전체 목록이다."
                    + " 연동 하나가 고를 수 있는 방 수에 상한이 있고, 중복을 뺀 id 수가 넘으면 제공자에게 묻기 전에 402로 막는다.")
    @ApiResponse(responseCode = "200", description = "저장 성공")
    @ApiResponse(responseCode = "402", description = "고를 수 있는 방 수를 넘었다. code=INTEGRATION_ROOM_LIMIT")
    @ApiResponse(responseCode = "404", description = "없는 연동")
    @ApiResponse(responseCode = "409", description = "제공자가 토큰을 거절했다. 다시 연결해야 한다")
    @ApiResponse(responseCode = "502", description = "제공자가 목록을 주지 못했다. 연동 상태는 그대로다")
    List<IntegrationRoomResponse> replaceRooms(Jwt accessToken, UUID id, RoomSelectionRequest request);
}
