package com.jaeychoi.omnime.domain.integration.connection;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 연동을 끊는다. 제공자 쪽 토큰을 먼저 폐기하고 우리 쪽 행을 지운다.
 *
 * <p>폐기가 실패해도 삭제는 진행된다. 사용자가 끊겠다고 했는데 제공자가 응답하지 않는다는 이유로
 * 토큰을 계속 들고 있는 것이 더 나쁘다.
 */
@RequiredArgsConstructor
public class DisconnectIntegration {

    private final IntegrationConnectionRepository connections;
    private final IntegrationOAuthGateway oauth;

    public void disconnect(UUID userId, UUID connectionId) {
        IntegrationConnection connection = connections
                .findByIdAndUserId(connectionId, userId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));

        oauth.revoke(connection.providerKey(), connection.accessToken());
        connections.deleteById(connection.id());
    }
}
