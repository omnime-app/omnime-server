package com.jaeychoi.omnime.domain.integration.connection;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;

class DisconnectIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();
    private final DisconnectIntegration disconnect = new DisconnectIntegration(connections, oauth);

    @Test
    void revokesTheProviderTokenAndDeletesTheConnection() {
        IntegrationConnection connection = connections.save(
                IntegrationConnection.connect(USER_ID, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW));

        disconnect.disconnect(USER_ID, connection.id());

        assertThat(oauth.revoked).containsExactly("access-1");
        assertThat(connections.saved).isEmpty();
    }

    @Test
    void refusesAnotherUsersConnection() {
        IntegrationConnection connection = connections.save(
                IntegrationConnection.connect(USER_ID, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW));

        assertThatThrownBy(() -> disconnect.disconnect(UUID.randomUUID(), connection.id()))
                .isInstanceOf(IntegrationConnectionNotFoundException.class);
        assertThat(connections.saved).hasSize(1);
    }
}
