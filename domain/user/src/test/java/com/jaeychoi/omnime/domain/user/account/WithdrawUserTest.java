package com.jaeychoi.omnime.domain.user.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.auth.model.AccessToken;
import com.jaeychoi.omnime.domain.user.auth.model.IssuedTokens;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryRefreshTokens;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.auth.usecase.TokenPairIssuer;
import com.jaeychoi.omnime.support.common.AfterCommit;

class WithdrawUserTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    /** 시험에는 트랜잭션이 없다. 커밋을 기다릴 것이 없으므로 곧바로 돌린다 — 실제 구현과 같은 규칙이다. */
    private static final AfterCommit IMMEDIATELY = Runnable::run;

    private final InMemoryUsers users = new InMemoryUsers();
    private final InMemoryRefreshTokens refreshTokens = new InMemoryRefreshTokens();
    private final TokenIssuer tokenIssuer =
            userId -> new AccessToken("access-for-" + userId, Instant.parse("2026-01-01T00:30:00Z"));
    private final TokenPairIssuer tokenPairs = new TokenPairIssuer(tokenIssuer, refreshTokens);
    private final WithdrawUser withdrawUser =
            new WithdrawUser(users, refreshTokens, IMMEDIATELY, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void deletesTheAccountAndRevokesEverySessionItHad() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));
        IssuedTokens tokens = tokenPairs.issueNewSession(user.id());

        withdrawUser.withdraw(user.id());

        assertThat(users.findById(user.id()))
                .as("탈퇴한 사용자는 조회되지 않는다. 행은 남지만 살아 있는 것으로 세지 않는다")
                .isEmpty();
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

    /**
     * <b>DB가 먼저, 세션 폐기는 커밋 뒤에.</b> 둘은 함께 롤백되지 않으므로 Redis를 먼저 하면 뒤이은
     * DB 작업이 실패해도 폐기는 이미 벌어진 뒤다. 반대 방향의 실패는 저장된 탈퇴 표시가 막는다.
     */
    @Test
    void revokesSessionsOnlyAfterTheDatabaseCommitted() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));
        IssuedTokens tokens = tokenPairs.issueNewSession(user.id());
        List<Runnable> deferred = new ArrayList<>();

        new WithdrawUser(users, refreshTokens, deferred::add, Clock.fixed(NOW, ZoneOffset.UTC)).withdraw(user.id());

        assertThat(users.findById(user.id())).as("탈퇴 표시는 곧바로 남는다").isEmpty();
        assertThat(refreshTokens.find(tokens.refreshToken().value()))
                .as("커밋 전에는 폐기하지 않는다 — 롤백되면 되돌릴 수 없다")
                .isPresent();

        deferred.forEach(Runnable::run);

        assertThat(refreshTokens.find(tokens.refreshToken().value())).isEmpty();
    }
}
