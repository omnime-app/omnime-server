package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.team.DetachTeamIntegrations;
import com.jaeychoi.omnime.domain.team.integration.TeamIntegrations;

import lombok.RequiredArgsConstructor;

/**
 * 모임 쪽 창구 {@link TeamIntegrations}를 연동 쪽 유스케이스로 채운다. 두 도메인은 서로를 모른다 — 엮는 일은 {@code app:api}가 한다.
 * 모임 잠금 안에서 불리고 DB만 바꾼다. 제공자 쪽 해제는 커밋 뒤({@link DetachTeamIntegrations}).
 */
@RequiredArgsConstructor
final class IntegrationSideTeamIntegrations implements TeamIntegrations {

    private final DetachTeamIntegrations detach;

    @Override
    public void ownerChanged(UUID teamId) {
        detach.ownerChanged(teamId);
    }

    @Override
    public void ended(UUID teamId) {
        detach.ended(teamId);
    }

    @Override
    public void restored(UUID teamId) {
        detach.restored(teamId);
    }

    @Override
    public void purged(UUID teamId) {
        detach.purged(teamId);
    }
}
