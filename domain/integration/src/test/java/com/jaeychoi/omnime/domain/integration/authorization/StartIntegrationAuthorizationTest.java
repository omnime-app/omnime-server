package com.jaeychoi.omnime.domain.integration.authorization;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotAvailableException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;

class StartIntegrationAuthorizationTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryProviders providers = new IntegrationFixture.InMemoryProviders();
    private final IntegrationFixture.InMemoryAuthorizationRequests requests =
            new IntegrationFixture.InMemoryAuthorizationRequests();
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();
    private final AuthorizationStateGenerator states = () -> "state-1";

    private final StartIntegrationAuthorization start = new StartIntegrationAuthorization(
            providers, requests, states, oauth, Duration.ofMinutes(10), Clock.fixed(NOW, ZoneOffset.UTC));

    /**
     * 콜백은 로그인 토큰 없이 서버로 온다. 그때 주인을 되찾는 단서가 state뿐이므로, 시작 시점에
     * 사용자·제공자와 함께 저장되어 있어야 한다.
     */
    @Test
    void storesTheStateAgainstTheUserAndProvider() {
        StartedAuthorization started = start.start(USER_ID, WEBEX);

        assertThat(started.state()).isEqualTo("state-1");

        AuthorizationRequest stored = requests.saved.get("state-1");
        assertThat(stored.userId()).isEqualTo(USER_ID);
        assertThat(stored.providerKey()).isEqualTo(WEBEX);
        assertThat(stored.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
    }

    @Test
    void refusesAProviderThatIsNotInTheCatalog() {
        assertThatThrownBy(() -> start.start(USER_ID, "telegram"))
                .isInstanceOf(IntegrationProviderNotFoundException.class);
        assertThat(requests.saved).isEmpty();
    }

    @Test
    void refusesAProviderThatIsNotAvailableYet() {
        assertThatThrownBy(() -> start.start(USER_ID, "slack"))
                .isInstanceOf(IntegrationProviderNotAvailableException.class);
        assertThat(requests.saved).isEmpty();
    }
}
