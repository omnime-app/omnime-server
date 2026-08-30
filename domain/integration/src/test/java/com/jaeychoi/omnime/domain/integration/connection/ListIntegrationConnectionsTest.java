package com.jaeychoi.omnime.domain.integration.connection;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;

class ListIntegrationConnectionsTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final ListIntegrationConnections list =
            new ListIntegrationConnections(connections, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void reportsAConnectedIntegrationAsConnected() {
        store(Duration.ofDays(60));

        assertThat(list.list(USER_ID))
                .singleElement()
                .extracting(IntegrationConnection::status)
                .isEqualTo(IntegrationConnectionStatus.CONNECTED);
    }

    /** 배치가 돌기를 기다리지 않는다. 만료는 조회 시점에 계산한다. */
    @Test
    void reportsAnExpiredRefreshTokenAsNeedingReconsent() {
        store(Duration.ofSeconds(-1));

        assertThat(list.list(USER_ID))
                .singleElement()
                .extracting(IntegrationConnection::status)
                .isEqualTo(IntegrationConnectionStatus.NEEDS_RECONSENT);
    }

    @Test
    void neverReturnsAnotherUsersConnections() {
        store(Duration.ofDays(60));

        assertThat(list.list(UUID.randomUUID())).isEmpty();
    }

    private void store(Duration refreshTokenLife) {
        connections.save(IntegrationConnection.connect(
                USER_ID,
                WEBEX,
                identity(),
                new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), refreshTokenLife),
                NOW));
    }
}
