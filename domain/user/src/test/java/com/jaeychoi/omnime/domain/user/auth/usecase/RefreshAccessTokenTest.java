package com.jaeychoi.omnime.domain.user.auth.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidRefreshTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.RefreshTokenReusedException;
import com.jaeychoi.omnime.domain.user.auth.model.AccessToken;
import com.jaeychoi.omnime.domain.user.auth.model.IssuedTokens;
import com.jaeychoi.omnime.domain.user.auth.model.RefreshToken;
import com.jaeychoi.omnime.domain.user.auth.model.RefreshTokenRecord;
import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

class RefreshAccessTokenTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryRefreshTokens refreshTokens = new InMemoryRefreshTokens();
    private final TokenIssuer tokenIssuer =
            userId -> new AccessToken("access-for-" + userId, Instant.parse("2026-01-01T00:30:00Z"));
    private final TokenPairIssuer tokenPairs = new TokenPairIssuer(tokenIssuer, refreshTokens);
    private final InMemoryUsers users =
            InMemoryUsers.with(new User(USER_ID, Nickname.of("리프레시"), ZoneId.of("Asia/Seoul")));
    private final RefreshAccessToken refresh = new RefreshAccessToken(refreshTokens, tokenPairs, users);

    /** 탈퇴가 세션 폐기를 커밋 뒤에 하므로 그 폐기가 실패해도, 갱신이 탈퇴한 사람에게 토큰을 내주지 않는다. */
    @Test
    void refusesToRefreshForAWithdrawnAccount() {
        IssuedTokens tokens = tokenPairs.issueNewSession(USER_ID);
        users.softDeleteById(USER_ID, Instant.parse("2026-01-01T00:00:00Z"));

        assertThatThrownBy(() -> refresh.refresh(tokens.refreshToken().value()))
                .isInstanceOf(InvalidRefreshTokenException.class)
                .isNotInstanceOf(RefreshTokenReusedException.class);
    }

    @Test
    void rotatesToANewTokenWithinTheSameFamily() {
        IssuedTokens first = tokenPairs.issueNewSession(USER_ID);

        IssuedTokens second = refresh.refresh(first.refreshToken().value());

        assertThat(second.refreshToken().value())
                .isNotEqualTo(first.refreshToken().value());
        assertThat(second.refreshToken().familyId())
                .as("회전은 계열을 유지해야 재사용 감지가 세션 단위로 동작한다")
                .isEqualTo(first.refreshToken().familyId());
    }

    @Test
    void reusingARotatedTokenRevokesTheWholeFamily() {
        IssuedTokens first = tokenPairs.issueNewSession(USER_ID);
        IssuedTokens second = refresh.refresh(first.refreshToken().value());

        // 공격자가 탈취한 옛 토큰을 다시 쓴다.
        assertThatThrownBy(() -> refresh.refresh(first.refreshToken().value()))
                .isInstanceOf(RefreshTokenReusedException.class);

        // 정상 사용자가 들고 있던 최신 토큰도 함께 무효가 되어야 한다.
        assertThatThrownBy(() -> refresh.refresh(second.refreshToken().value()))
                .isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void unknownTokenIsRejectedWithoutRevokingAnything() {
        IssuedTokens live = tokenPairs.issueNewSession(USER_ID);

        assertThatThrownBy(() -> refresh.refresh("never-issued")).isInstanceOf(InvalidRefreshTokenException.class);

        assertThat(refreshTokens.find(live.refreshToken().value())).isPresent();
    }

    @Test
    void signOutRevokesTheFamilySoTheChainCannotContinue() {
        IssuedTokens tokens = tokenPairs.issueNewSession(USER_ID);

        refresh.signOut(tokens.refreshToken().value());

        assertThatThrownBy(() -> refresh.refresh(tokens.refreshToken().value()))
                .isInstanceOf(InvalidRefreshTokenException.class);
    }

    /** 회전이 끝난 뒤에 같은 토큰이 다시 오는 것은 재사용이다. 읽는 순간 이미 쓰여 있다. */
    @Test
    void aTokenPresentedAgainAfterItsRotationFinishedIsTreatedAsReuse() {
        IssuedTokens tokens = tokenPairs.issueNewSession(USER_ID);
        String value = tokens.refreshToken().value();

        refresh.refresh(value);

        assertThatThrownBy(() -> refresh.refresh(value)).isInstanceOf(RefreshTokenReusedException.class);
    }

    /**
     * 겹친 요청에서 진 쪽은 계열을 죽이지 않는다. 죽이면 <b>이 사이에 이긴 요청이 받아 간 새 토큰</b>이
     * 함께 사라져, 200을 받은 클라이언트가 다음 갱신에서 영문 없이 로그아웃된다.
     */
    @Test
    void theLoserOfAConcurrentRotationDoesNotRevokeTheFamily() {
        RotationLostAfterReading store = new RotationLostAfterReading(USER_ID);
        RefreshAccessToken racing = new RefreshAccessToken(store, new TokenPairIssuer(tokenIssuer, store), users);

        assertThatThrownBy(() -> racing.refresh("live-token"))
                .isInstanceOf(InvalidRefreshTokenException.class)
                .isNotInstanceOf(RefreshTokenReusedException.class);
        assertThat(store.revokedFamilies).as("경합에서 진 요청이 계열을 폐기하면 안 된다").isZero();
    }

    /**
     * 읽을 때는 살아 있었는데 표시에서 지는 저장소. 실제 경합에서 진 요청이 보는 것과 같은 순서를
     * 손으로 만든다 — 스레드를 띄우면 이기고 지는 쪽이 실행마다 달라져 무엇을 주장했는지 흐려진다.
     */
    private static final class RotationLostAfterReading implements RefreshTokenStore {

        private final UUID userId;
        private final UUID familyId = UUID.randomUUID();
        private int revokedFamilies;

        private RotationLostAfterReading(UUID userId) {
            this.userId = userId;
        }

        @Override
        public RefreshToken issue(UUID owner, UUID family) {
            return new RefreshToken("rotated", family, Instant.parse("2026-01-15T00:00:00Z"));
        }

        @Override
        public Optional<RefreshTokenRecord> find(String value) {
            return Optional.of(new RefreshTokenRecord(value, userId, familyId, false));
        }

        @Override
        public boolean markUsed(String value) {
            return false;
        }

        @Override
        public void revokeFamily(UUID owner, UUID family) {
            revokedFamilies++;
        }

        @Override
        public void revokeAllForUser(UUID owner) {
            revokedFamilies++;
        }
    }
}
