package com.jaeychoi.omnime.domain.integration;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class RefreshIntegrationConnectionTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();

    private final RefreshIntegrationConnection refresh = new RefreshIntegrationConnection(
            connections, oauth, Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void leavesAStillFreshAccessTokenAlone() {
        IntegrationConnection connection = store(Duration.ofDays(3), Duration.ofDays(60));

        IntegrationConnection result = refresh.refresh(USER_ID, connection.id());

        assertThat(result.accessToken()).isEqualTo("access-1");
    }

    /** 새 리프레시 토큰이 오면 바꿔 끼운다. 옛 것을 들고 있으면 제공자가 무효로 본 순간 조용히 죽는다. */
    @Test
    void replacesTheStoredRefreshTokenWithWhateverTheResponseReturns() {
        IntegrationConnection connection = store(Duration.ofMinutes(1), Duration.ofDays(60));

        IntegrationConnection result = refresh.refresh(USER_ID, connection.id());

        assertThat(result.accessToken()).isEqualTo("access-2");
        assertThat(result.refreshToken()).isEqualTo("refresh-2");
        assertThat(result.accessTokenExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(14)));
        assertThat(result.refreshTokenExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(90)));
        assertThat(connections.saved.get(connection.id()).refreshToken()).isEqualTo("refresh-2");
    }

    /** 갱신 응답이 리프레시 토큰을 주지 않는 제공자도 있다. 쓰던 것을 버리면 다음 갱신이 불가능해진다. */
    @Test
    void keepsTheOldRefreshTokenWhenTheResponseOmitsOne() {
        IntegrationConnection connection = store(Duration.ofMinutes(1), Duration.ofDays(60));
        oauth.refreshed = new IntegrationTokens("access-2", null, Duration.ofDays(14), null);

        IntegrationConnection result = refresh.refresh(USER_ID, connection.id());

        assertThat(result.refreshToken()).isEqualTo("refresh-1");
        assertThat(result.refreshTokenExpiresAt()).isEqualTo(connection.refreshTokenExpiresAt());
    }

    /** 제공자가 리프레시 토큰을 거절하면 다시 시도해도 소용없다. 사용자가 다시 연결해야 한다. */
    @Test
    void movesToNeedsReconsentWhenTheProviderRejectsTheRefreshToken() {
        IntegrationConnection connection = store(Duration.ofMinutes(1), Duration.ofDays(60));
        oauth.refreshFailure = new IntegrationRefreshRejectedException("invalid_grant");

        assertThatThrownBy(() -> refresh.refresh(USER_ID, connection.id()))
                .isInstanceOf(IntegrationNeedsReconsentException.class);

        assertThat(connections.saved.get(connection.id()).status())
                .isEqualTo(IntegrationConnectionStatus.NEEDS_RECONSENT);
        assertThat(connections.saved)
                .as("연동을 지우지 않는다. 사라지면 사용자에게 아무것도 설명하지 못한다")
                .hasSize(1);
    }

    /** 제공자가 잠깐 흔들렸을 뿐인데 멀쩡한 연동을 재동의로 떨어뜨리면 안 된다. */
    @Test
    void leavesTheStatusAloneWhenTheFailureIsTransient() {
        IntegrationConnection connection = store(Duration.ofMinutes(1), Duration.ofDays(60));
        oauth.refreshFailure = new IntegrationTokenExchangeFailedException("timeout");

        assertThatThrownBy(() -> refresh.refresh(USER_ID, connection.id()))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);

        assertThat(connections.saved.get(connection.id()).status()).isEqualTo(IntegrationConnectionStatus.CONNECTED);
    }

    /** 리프레시 토큰이 이미 만료됐으면 제공자에게 물어볼 것도 없다. */
    @Test
    void doesNotEvenTryWhenTheRefreshTokenHasExpired() {
        IntegrationConnection connection = store(Duration.ofMinutes(1), Duration.ofSeconds(-1));
        oauth.refreshFailure = new IllegalStateException("provider must not be called");

        assertThatThrownBy(() -> refresh.refresh(USER_ID, connection.id()))
                .isInstanceOf(IntegrationNeedsReconsentException.class);
        assertThat(connections.saved.get(connection.id()).status())
                .isEqualTo(IntegrationConnectionStatus.NEEDS_RECONSENT);
    }

    @Test
    void refusesAnotherUsersConnection() {
        IntegrationConnection connection = store(Duration.ofMinutes(1), Duration.ofDays(60));

        assertThatThrownBy(() -> refresh.refresh(UUID.randomUUID(), connection.id()))
                .isInstanceOf(IntegrationConnectionNotFoundException.class);
    }

    private IntegrationConnection store(Duration accessTokenLife, Duration refreshTokenLife) {
        IntegrationConnection connection = IntegrationConnection.connect(
                USER_ID,
                WEBEX,
                identity(),
                new IntegrationTokens("access-1", "refresh-1", accessTokenLife, refreshTokenLife),
                NOW);
        return connections.save(connection);
    }
}
