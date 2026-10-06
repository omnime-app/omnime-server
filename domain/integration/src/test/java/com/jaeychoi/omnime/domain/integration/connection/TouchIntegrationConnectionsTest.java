package com.jaeychoi.omnime.domain.integration.connection;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;

/**
 * 주기적인 터치가 지키는 약속은 하나다 — <b>사용자가 끊기 전에는 연동이 살아 있다.</b> 그러려면
 * 갱신이 필요한 것만 고르고, 하나가 넘어져도 나머지를 세우고, 이미 끝난 연동을 다시 두들겨 상태를
 * 더 나쁘게 만들지 않아야 한다.
 */
class TouchIntegrationConnectionsTest {

    private static final Instant NOW = Instant.parse("2026-09-01T00:00:00Z");
    private static final Duration LEEWAY = Duration.ofHours(6);
    private static final Duration LOCK_TTL = Duration.ofMinutes(5);
    private static final UUID USER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final RecordingOAuth oauth = new RecordingOAuth();
    private final RecordingLock lock = new RecordingLock();

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final RefreshIntegrationConnection refresh =
            new RefreshIntegrationConnection(connections, oauth, Duration.ofMinutes(5), clock);
    private final TouchIntegrationConnections touch =
            new TouchIntegrationConnections(connections, refresh, lock, LEEWAY, 100, LOCK_TTL, clock);

    /**
     * 요청 경로의 여유 시간(5분)이 아니라 터치의 여유 시간(6시간)으로 고른다. 창과 갱신 판단이 서로
     * 다르면 골라 놓고 아무것도 하지 않는 회차가 돈다.
     */
    @Test
    void refreshesOnlyTheConnectionsWhoseAccessTokenIsAboutToExpire() {
        IntegrationConnection expiringSoon = store("expiring", Duration.ofHours(1), Duration.ofDays(60));
        IntegrationConnection stillFresh = store("fresh", Duration.ofDays(3), Duration.ofDays(60));

        int refreshed = touch.touch();

        assertThat(refreshed).isEqualTo(1);
        assertThat(oauth.refreshedTokens).containsExactly("refresh-expiring");
        assertThat(connections.saved.get(expiringSoon.id()).accessToken()).isEqualTo("renewed");
        assertThat(connections.saved.get(stillFresh.id()).accessToken()).isEqualTo("access-fresh");
    }

    /** 갱신 응답의 리프레시 토큰으로 갈아 끼워야 회전이 이어진다. 옛 것을 들고 있으면 다음이 없다. */
    @Test
    void rotatesTheStoredRefreshTokenSoTheProviderNeverSeesAnUnusedOne() {
        IntegrationConnection connection = store("quiet", Duration.ofHours(1), Duration.ofDays(60));

        touch.touch();

        IntegrationConnection touched = connections.saved.get(connection.id());
        assertThat(touched.refreshToken()).isEqualTo("rotated");
        assertThat(touched.refreshTokenExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(90)));
        assertThat(touched.status()).isEqualTo(IntegrationConnectionStatus.CONNECTED);
    }

    /** 한 연동의 실패가 나머지를 막으면 뒤에 있는 멀쩡한 연동이 이번 회차를 통째로 건너뛴다. */
    @Test
    void keepsGoingAfterOneConnectionFails() {
        IntegrationConnection failing = store("failing", Duration.ofHours(1), Duration.ofDays(60));
        IntegrationConnection healthy = store("healthy", Duration.ofHours(2), Duration.ofDays(60));
        oauth.failFor("refresh-failing", new IntegrationTokenExchangeFailedException("timeout"));

        int refreshed = touch.touch();

        assertThat(refreshed).isEqualTo(1);
        assertThat(connections.saved.get(healthy.id()).accessToken()).isEqualTo("renewed");
        assertThat(connections.saved.get(failing.id()).accessToken()).isEqualTo("access-failing");
        assertThat(connections.saved.get(failing.id()).status())
                .as("일시적 실패는 상태를 건드리지 않는다. 다음 회차가 같은 연동을 다시 고른다")
                .isEqualTo(IntegrationConnectionStatus.CONNECTED);
    }

    /** 오류가 예외가 아니라 {@code Error}로 와도 회차가 통째로 죽으면 안 된다. */
    @Test
    void keepsGoingWhenOneConnectionThrowsAnError() {
        IntegrationConnection failing = store("failing", Duration.ofHours(1), Duration.ofDays(60));
        IntegrationConnection healthy = store("healthy", Duration.ofHours(2), Duration.ofDays(60));
        oauth.failFor("refresh-failing", new NoSuchMethodError("provider adapter is out of date"));

        int refreshed = touch.touch();

        assertThat(refreshed).isEqualTo(1);
        assertThat(connections.saved.get(healthy.id()).accessToken()).isEqualTo("renewed");
        assertThat(connections.saved.get(failing.id()).status()).isEqualTo(IntegrationConnectionStatus.CONNECTED);
    }

    /**
     * 이미 재동의가 필요한 연동은 다시 두들겨도 달라지는 것이 없다. 제공자에게 소용없는 요청만 남고,
     * 그 요청이 실패하면 사용자에게 보여 줄 이유가 하나 더 늘 뿐이다.
     */
    @Test
    void leavesAConnectionThatAlreadyNeedsReconsentAlone() {
        IntegrationConnection connection = store("reconsent", Duration.ofHours(1), Duration.ofDays(60));
        connections.save(connection.needingReconsent());

        int refreshed = touch.touch();

        assertThat(refreshed).isZero();
        assertThat(oauth.refreshedTokens).isEmpty();
        assertThat(connections.saved.get(connection.id()).accessToken())
                .as("토큰을 그대로 남긴다. 사용자에게 무엇이 끊겼는지 보여야 한다")
                .isEqualTo("access-reconsent");
    }

    /**
     * 만료를 주지 않는 제공자(Slack 기본 발급)의 토큰은 갱신할 이유가 없다. 대상으로 보면 리프레시
     * 토큰 없이 제공자를 두들기게 되고, 그 실패가 멀쩡한 연동을 재동의로 떨어뜨린다.
     *
     * <p>그런 연동은 리프레시 토큰 회전 문제도 없다 — 만료를 주지 않는 제공자는 리프레시 토큰도 함께
     * 주지 않으므로 미사용 폐기의 대상 자체가 아니다.
     */
    @Test
    void neverCallsTheProviderForATokenWithoutAnExpiry() {
        IntegrationConnection connection = connections.save(IntegrationConnection.connect(
                USER_ID,
                IntegrationFixture.TEAM_ID,
                WEBEX,
                identity(),
                new IntegrationTokens("access-forever", null, null, null),
                NOW));

        int refreshed = touch.touch();

        assertThat(refreshed).isZero();
        assertThat(oauth.refreshedTokens).isEmpty();
        assertThat(connections.saved.get(connection.id()).status()).isEqualTo(IntegrationConnectionStatus.CONNECTED);
    }

    /**
     * <b>한 회차는 한 대만 돈다.</b> 회전형 리프레시 토큰에서 갱신이 겹치면 낭비가 아니라 손실이다 —
     * 늦게 도착한 쪽은 이미 회전된 토큰을 들고 가 거절당하고, 그 거절이 멀쩡한 연동을 끊는다.
     */
    @Test
    void skipsTheRoundWhenAnotherInstanceIsAlreadyRunningIt() {
        store("held", Duration.ofHours(1), Duration.ofDays(60));
        lock.heldByAnother = true;

        int refreshed = touch.touch();

        assertThat(refreshed).isZero();
        assertThat(oauth.refreshedTokens).as("제공자를 부르지도 않는다").isEmpty();
    }

    /** 회차가 끝나면 놓아 준다. 붙들고 있으면 다음 회차가 수명만큼 밀린다. */
    @Test
    void releasesTheLockWhenTheRoundEnds() {
        store("due", Duration.ofHours(1), Duration.ofDays(60));

        touch.touch();

        assertThat(lock.released).containsExactly(lock.issued.getFirst());
    }

    /** 한 연동이 넘어져도 잠금은 풀려야 한다. 실패했다고 붙들면 다음 회차가 통째로 밀린다. */
    @Test
    void releasesTheLockEvenWhenTheRoundBlowsUp() {
        IntegrationConnection failing = store("failing", Duration.ofHours(1), Duration.ofDays(60));
        oauth.failFor("refresh-failing", new IntegrationTokenExchangeFailedException("provider down"));

        touch.touch();

        assertThat(failing).isNotNull();
        assertThat(lock.released).hasSize(1);
    }

    /** 상한에 걸려 잘리는 쪽은 언제나 덜 급한 연동이어야 한다. */
    @Test
    void takesTheMostUrgentConnectionsFirstWhenTheBatchIsFull() {
        IntegrationConnection later = store("later", Duration.ofHours(5), Duration.ofDays(60));
        IntegrationConnection sooner = store("sooner", Duration.ofHours(1), Duration.ofDays(60));
        TouchIntegrationConnections oneAtATime =
                new TouchIntegrationConnections(connections, refresh, lock, LEEWAY, 1, LOCK_TTL, clock);

        int refreshed = oneAtATime.touch();

        assertThat(refreshed).isEqualTo(1);
        assertThat(connections.saved.get(sooner.id()).accessToken()).isEqualTo("renewed");
        assertThat(connections.saved.get(later.id()).accessToken()).isEqualTo("access-later");
    }

    private IntegrationConnection store(String name, Duration accessTokenLife, Duration refreshTokenLife) {
        return connections.save(IntegrationConnection.connect(
                USER_ID,
                IntegrationFixture.TEAM_ID,
                WEBEX,
                new IntegrationIdentity(name, name + "@example.com", null),
                new IntegrationTokens("access-" + name, "refresh-" + name, accessTokenLife, refreshTokenLife),
                NOW));
    }

    /** 표식을 실제로 발급하고 되돌려받는지 본다 — 남의 잠금을 푸는 사고는 표식이 있어야 막힌다. */
    private static final class RecordingLock implements IntegrationTokenTouchLock {

        private final List<String> issued = new ArrayList<>();
        private final List<String> released = new ArrayList<>();
        private boolean heldByAnother;

        @Override
        public Optional<String> tryAcquire(Duration ttl) {
            if (heldByAnother) {
                return Optional.empty();
            }
            String token = "token-" + issued.size();
            issued.add(token);
            return Optional.of(token);
        }

        @Override
        public void release(String token) {
            released.add(token);
        }
    }

    /** 어느 리프레시 토큰이 실제로 제공자에 닿았는지를 남긴다. 회전이 이어지는지가 그것으로 보인다. */
    private static final class RecordingOAuth implements IntegrationOAuthGateway {

        private final List<String> refreshedTokens = new ArrayList<>();
        private String failingToken;
        private Throwable failure;

        void failFor(String refreshToken, Throwable failure) {
            this.failingToken = refreshToken;
            this.failure = failure;
        }

        @Override
        public java.net.URI authorizeUrl(String providerKey, String state) {
            throw new UnsupportedOperationException("touch never starts an authorization");
        }

        @Override
        public IntegrationTokens exchangeCode(String providerKey, String code) {
            throw new UnsupportedOperationException("touch never exchanges a code");
        }

        @Override
        public IntegrationTokens refresh(String providerKey, String refreshToken) {
            refreshedTokens.add(refreshToken);
            if (refreshToken.equals(failingToken)) {
                throw sneak(failure);
            }
            return new IntegrationTokens("renewed", "rotated", Duration.ofDays(14), Duration.ofDays(90));
        }

        @Override
        public void revoke(String providerKey, String accessToken) {
            throw new UnsupportedOperationException("touch never revokes");
        }

        /** {@code Error}까지 던져 보려면 검사 예외 규칙을 우회해야 한다. 테스트 대역 안에서만 쓴다. */
        @SuppressWarnings("unchecked")
        private static <T extends Throwable> RuntimeException sneak(Throwable failure) throws T {
            throw (T) failure;
        }
    }
}
