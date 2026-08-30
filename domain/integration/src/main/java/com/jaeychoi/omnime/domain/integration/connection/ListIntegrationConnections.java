package com.jaeychoi.omnime.domain.integration.connection;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ListIntegrationConnections {

    private final IntegrationConnectionRepository connections;
    private final Clock clock;

    /** 상태는 저장된 값이 아니라 지금 시점으로 계산해 내려보낸다. */
    public List<IntegrationConnection> list(UUID userId) {
        Instant now = clock.instant();
        return connections.findAllByUserId(userId).stream()
                .map(connection -> connection.withEffectiveStatusAt(now))
                .toList();
    }
}
