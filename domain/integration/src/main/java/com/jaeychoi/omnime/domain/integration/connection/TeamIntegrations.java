package com.jaeychoi.omnime.domain.integration.connection;

import java.util.List;

import com.jaeychoi.omnime.domain.integration.team.IntegrationTeam;

/** 모임 하나와 그 모임에 붙은 연동, 연결한 차례. */
public record TeamIntegrations(IntegrationTeam team, List<TeamIntegration> connections) {

    public TeamIntegrations {
        connections = List.copyOf(connections);
    }
}
