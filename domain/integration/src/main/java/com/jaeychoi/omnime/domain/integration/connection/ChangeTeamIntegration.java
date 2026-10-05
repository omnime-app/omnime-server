package com.jaeychoi.omnime.domain.integration.connection;

import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;

import lombok.RequiredArgsConstructor;

/**
 * 모임장이 연동 하나를 고친다 — 반영 방식 바꾸기와 새로고침. 멤버는 보기만 한다(10/05 정함 Q1·Q2). 경로의 모임과 연동의 모임이
 * 다르면 404다.
 */
@RequiredArgsConstructor
public class ChangeTeamIntegration {

    private final IntegrationTeams teams;
    private final IntegrationConnectionRepository connections;
    private final RefreshIntegrationConnection refresh;

    /** 반영 방식을 바꾼다. 다음에 끝나는 해석부터 이 값으로 판정한다. */
    public IntegrationConnection changeAutomation(
            UUID userId, UUID teamId, UUID connectionId, IntegrationAutomationMode mode) {
        IntegrationConnection connection = owned(userId, teamId, connectionId);
        return connection.automationMode() == mode ? connection : connections.save(connection.withAutomationMode(mode));
    }

    /** 토큰을 지금 갈아 끼운다. 재동의가 필요하면 그 상태로 내리고 409다. */
    public IntegrationConnection refresh(UUID userId, UUID teamId, UUID connectionId) {
        return refresh.refresh(owned(userId, teamId, connectionId));
    }

    private IntegrationConnection owned(UUID userId, UUID teamId, UUID connectionId) {
        teams.requireOwner(userId, teamId);
        return connections
                .findLiveByIdAndTeamId(connectionId, teamId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));
    }
}
