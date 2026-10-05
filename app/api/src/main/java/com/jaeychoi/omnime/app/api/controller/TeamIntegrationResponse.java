package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAutomationMode;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.TeamIntegration;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeam;

/**
 * 모임에 붙은 연동 한 줄(2026-10-05 연동 모임 서버 설계 6절). 설정 › 연동과 모임 화면의 연동 시트가 함께 쓴다.
 *
 * <p>멤버에게는 지금 쓰는 연동 응답보다 좁게 준다 — 이메일·외부 계정 id·토큰 만료 시각을 싣지 않는다. 반영 방식({@code
 * automationMode})은 모임장에게만 있고 멤버에게는 비어 있다.
 *
 * @param paused 모임이 삭제 대기라 대화를 읽지 않는다. 되살리면 다시 읽는다
 * @param connectedBy 연동한 사람(모임장). 이름은 익명화된 사람이면 비어 있다
 * @param rooms 고른 대화방. 우리 저장소에서만 읽는다
 */
public record TeamIntegrationResponse(
        UUID id,
        String providerKey,
        String accountLabel,
        IntegrationConnectionStatus status,
        boolean paused,
        IntegrationAutomationMode automationMode,
        ConnectedByResponse connectedBy,
        List<SelectedRoomResponse> rooms,
        Instant connectedAt) {

    public record ConnectedByResponse(UUID userId, String name) {}

    public record SelectedRoomResponse(String externalRoomId, String name) {}

    static TeamIntegrationResponse of(
            IntegrationTeam team, TeamIntegration integration, UUID viewerId, Map<UUID, String> names) {
        IntegrationConnection connection = integration.connection();
        return new TeamIntegrationResponse(
                connection.id(),
                connection.providerKey(),
                connection.accountLabel(),
                connection.status(),
                team.paused(),
                team.ownedBy(viewerId) ? connection.automationMode() : null,
                new ConnectedByResponse(connection.userId(), names.get(connection.userId())),
                integration.rooms().stream()
                        .map(room -> new SelectedRoomResponse(room.externalId(), room.name()))
                        .toList(),
                connection.connectedAt());
    }
}
