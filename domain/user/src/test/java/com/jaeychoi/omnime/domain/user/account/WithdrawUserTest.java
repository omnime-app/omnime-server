package com.jaeychoi.omnime.domain.user.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.auth.model.AccessToken;
import com.jaeychoi.omnime.domain.user.auth.model.IssuedTokens;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.domain.user.auth.usecase.SocialSignInTest;
import com.jaeychoi.omnime.domain.user.auth.usecase.TokenPairIssuer;

class WithdrawUserTest {

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final SocialSignInTest.InMemoryRefreshTokens refreshTokens = new SocialSignInTest.InMemoryRefreshTokens();
    private final TokenIssuer tokenIssuer =
            userId -> new AccessToken("access-for-" + userId, Instant.parse("2026-01-01T00:30:00Z"));
    private final TokenPairIssuer tokenPairs = new TokenPairIssuer(tokenIssuer, refreshTokens);
    private final WithdrawUser withdrawUser = new WithdrawUser(users, refreshTokens);

    @Test
    void deletesTheAccountAndRevokesEverySessionItHad() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));
        IssuedTokens tokens = tokenPairs.issueNewSession(user.id());

        withdrawUser.withdraw(user.id());

        assertThat(users.findById(user.id())).isEmpty();
        assertThat(refreshTokens.find(tokens.refreshToken().value()))
                .as("탈퇴하면 그 사용자의 리프레시 토큰도 함께 폐기돼야 한다")
                .isEmpty();
    }

    @Test
    void withdrawingAnUnknownUserFails() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> withdrawUser.withdraw(gone)).isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void doesNotTouchAnotherUsersSession() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));
        IssuedTokens ownTokens = tokenPairs.issueNewSession(user.id());

        User other = User.create("다른사람", ZoneId.of("Asia/Seoul"));
        users.register(other, SocialIdentity.of(other.id(), otherIdentity()));
        IssuedTokens otherTokens = tokenPairs.issueNewSession(other.id());

        withdrawUser.withdraw(user.id());

        assertThat(refreshTokens.find(otherTokens.refreshToken().value())).isPresent();
        assertThat(users.findById(other.id())).isPresent();
        assertThat(ownTokens).isNotNull();
    }

    private static VerifiedIdentity identity() {
        return new VerifiedIdentity(SocialProvider.KAKAO, "kakao-sub-1", "a@example.com", true);
    }

    private static VerifiedIdentity otherIdentity() {
        return new VerifiedIdentity(SocialProvider.KAKAO, "kakao-sub-2", "b@example.com", true);
    }
}
