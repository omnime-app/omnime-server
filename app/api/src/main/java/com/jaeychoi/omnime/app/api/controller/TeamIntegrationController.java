package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.IntegrationController.AuthorizationResponse;
import com.jaeychoi.omnime.app.api.controller.spec.TeamIntegrationApiSpec;
import com.jaeychoi.omnime.domain.integration.authorization.StartIntegrationAuthorization;
import com.jaeychoi.omnime.domain.integration.connection.ChangeTeamIntegration;
import com.jaeychoi.omnime.domain.integration.connection.DisconnectIntegration;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationAutomationMode;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.ListTeamIntegrations;
import com.jaeychoi.omnime.domain.integration.connection.TeamIntegrations;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomSelection;
import com.jaeychoi.omnime.domain.integration.room.ListIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.room.ListSelectedIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.room.ReplaceIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

import lombok.RequiredArgsConstructor;

/**
 * 모임에 붙은 메신저 연동(2026-10-05 연동 모임 서버 설계 6절). 연동 관리 — 붙이기·방 고르기·반영 방식·해제 — 는 모임장만 하고(아니면
 * 403 {@code TEAM_OWNER_ONLY}), 멤버는 보기만 한다. 멤버가 아니면 404다. 경로의 모임과 연동의 모임이 다르면 404다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/teams/{teamId}/integrations")
public class TeamIntegrationController implements TeamIntegrationApiSpec {

    private final ListTeamIntegrations listTeamIntegrations;
    private final StartIntegrationAuthorization startIntegrationAuthorization;
    private final ChangeTeamIntegration changeTeamIntegration;
    private final DisconnectIntegration disconnectIntegration;
    private final ListIntegrationRooms listIntegrationRooms;
    private final ListSelectedIntegrationRooms listSelectedIntegrationRooms;
    private final ReplaceIntegrationRooms replaceIntegrationRooms;
    private final IntegrationTeams integrationTeams;
    private final ScheduleMembers members;

    @Override
    @GetMapping
    public TeamIntegrationsResponse list(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        TeamIntegrations found = listTeamIntegrations.ofTeam(userId, teamId);
        Map<UUID, String> names = members.nicknamesOf(List.of(found.team().ownerId()));
        return new TeamIntegrationsResponse(
                names.get(found.team().ownerId()),
                found.team().paused(),
                found.connections().stream()
                        .map(integration -> TeamIntegrationResponse.of(found.team(), integration, userId, names))
                        .toList());
    }

    @Override
    @PostMapping("/{providerKey}/authorization")
    public AuthorizationResponse startAuthorization(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId, @PathVariable String providerKey) {
        return AuthorizationResponse.from(
                startIntegrationAuthorization.start(AuthenticatedUserId.of(accessToken), teamId, providerKey));
    }

    @Override
    @PatchMapping("/{id}")
    public TeamIntegrationResponse change(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID teamId,
            @PathVariable UUID id,
            @Valid @RequestBody ChangeIntegrationRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        return responseOf(
                userId, teamId, changeTeamIntegration.changeAutomation(userId, teamId, id, request.automationMode()));
    }

    @Override
    @PostMapping("/{id}/refresh")
    public TeamIntegrationResponse refresh(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        return responseOf(userId, teamId, changeTeamIntegration.refresh(userId, teamId, id));
    }

    @Override
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> disconnect(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId, @PathVariable UUID id) {
        disconnectIntegration.disconnect(AuthenticatedUserId.of(accessToken), teamId, id);
        return ResponseEntity.noContent().build();
    }

    /** 우리 테이블만 읽는다. 외부를 부르지 않으므로 화면이 곧바로 그려진다. 멤버 누구나 본다. */
    @Override
    @GetMapping("/{id}/rooms")
    public List<IntegrationRoomResponse> rooms(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId, @PathVariable UUID id) {
        return listSelectedIntegrationRooms.list(AuthenticatedUserId.of(accessToken), teamId, id).stream()
                .map(IntegrationRoomResponse::from)
                .toList();
    }

    /** 제공자에게 물어 전체를 가져온다. 외부 호출이라 느릴 수 있고, 모임장이 고를 때만 부른다. */
    @Override
    @GetMapping("/{id}/rooms/available")
    public List<IntegrationRoomResponse> availableRooms(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId, @PathVariable UUID id) {
        return listIntegrationRooms.list(AuthenticatedUserId.of(accessToken), teamId, id).stream()
                .map(IntegrationRoomResponse::from)
                .toList();
    }

    @Override
    @PutMapping("/{id}/rooms")
    public List<IntegrationRoomResponse> replaceRooms(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID teamId,
            @PathVariable UUID id,
            @Valid @RequestBody RoomSelectionRequest request) {
        return replaceIntegrationRooms
                .replace(AuthenticatedUserId.of(accessToken), teamId, id, request.externalRoomIds())
                .stream()
                .map(IntegrationRoomResponse::from)
                .toList();
    }

    private TeamIntegrationResponse responseOf(UUID userId, UUID teamId, IntegrationConnection connection) {
        return TeamIntegrationResponse.of(
                integrationTeams.requireOwner(userId, teamId),
                listTeamIntegrations.one(connection),
                userId,
                members.nicknamesOf(List.of(connection.userId())));
    }

    /**
     * 모임 화면의 연동 시트.
     *
     * @param ownerName 연동을 관리하는 모임장의 이름(멤버 바닥글 "연동은 모임장 ‘…’ 님이 관리해요"). 익명화된 사람이면 비어 있다
     * @param paused 모임이 삭제 대기라 대화를 읽지 않는다(모임장만 이 모임을 본다)
     * @param connections 연결한 차례. 끝난 모임은 연동이 해제돼 비어 있다
     */
    public record TeamIntegrationsResponse(
            String ownerName, boolean paused, List<TeamIntegrationResponse> connections) {}

    /** 모임장이 바꾸는 반영 방식. 자동이면 확실한 일정은 모임 일정으로 바로 만들고 모든 멤버에게 참여를 요청한다. */
    public record ChangeIntegrationRequest(@NotNull IntegrationAutomationMode automationMode) {}

    /**
     * 고른 방 전체를 담는다. 추가·삭제를 따로 받으면 클라이언트가 순서를 틀렸을 때 서버 상태가 화면과 어긋난다. 빈 배열은 "아무것도
     * 고르지 않았다"는 뜻이고 그대로 반영된다.
     */
    public record RoomSelectionRequest(@NotNull List<@NotBlank String> externalRoomIds) {}

    /** 목록과 선택 상태를 함께 싣는다. 나누면 클라이언트가 두 번 조회하고 그 사이에 어긋난다. */
    public record IntegrationRoomResponse(String externalRoomId, String name, boolean selected) {

        static IntegrationRoomResponse from(IntegrationRoomSelection room) {
            return new IntegrationRoomResponse(room.externalId(), room.name(), room.selected());
        }
    }
}
