package com.jaeychoi.omnime.domain.user.auth.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.auth.exception.InvalidRefreshTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.RefreshTokenReusedException;
import com.jaeychoi.omnime.domain.user.auth.model.AccessToken;
import com.jaeychoi.omnime.domain.user.auth.model.IssuedTokens;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

class RefreshAccessTokenTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final SocialSignInTest.InMemoryRefreshTokens refreshTokens = new SocialSignInTest.InMemoryRefreshTokens();
    private final TokenIssuer tokenIssuer =
            userId -> new AccessToken("access-for-" + userId, Instant.parse("2026-01-01T00:30:00Z"));
    private final TokenPairIssuer tokenPairs = new TokenPairIssuer(tokenIssuer, refreshTokens);
    private final RefreshAccessToken refresh = new RefreshAccessToken(refreshTokens, tokenPairs);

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

    @Test
    void concurrentRefreshLetsOnlyOneWinAndRevokesTheFamily() {
        IssuedTokens tokens = tokenPairs.issueNewSession(USER_ID);
        String value = tokens.refreshToken().value();

        refresh.refresh(value);

        // 같은 토큰으로 들어온 두 번째 요청은 재사용과 구분되지 않는다. 안전한 쪽으로 처리한다.
        assertThatThrownBy(() -> refresh.refresh(value)).isInstanceOf(RefreshTokenReusedException.class);
    }
}
