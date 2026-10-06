package com.jaeychoi.omnime.domain.integration.connection;

import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;

import lombok.RequiredArgsConstructor;

/**
 * 모임장이 연동 하나를 새로고침한다. 멤버는 보기만 한다(10/05 정함 Q1·Q2). 경로의 모임과 연동의 모임이 다르면 404다.
 *
 * <p>연동에는 반영 방식이 없다 — 모임 연동에서 찾은 일정은 언제나 모임의 "AI가 찾은 일정"으로 올라오고 멤버가 확인해 만든다
 * (2026-10-05 사용자 결정).
 */
@RequiredArgsConstructor
public class RefreshTeamIntegration {

    private final IntegrationTeams teams;
    private final IntegrationConnectionRepository connections;
    private final RefreshIntegrationConnection refresh;

    /** 토큰을 지금 갈아 끼운다. 재동의가 필요하면 그 상태로 내리고 409다. */
    public IntegrationConnection refresh(UUID userId, UUID teamId, UUID connectionId) {
        teams.requireOwner(userId, teamId);
        IntegrationConnection connection = connections
                .findLiveByIdAndTeamId(connectionId, teamId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));
        return refresh.refresh(connection);
    }
}
