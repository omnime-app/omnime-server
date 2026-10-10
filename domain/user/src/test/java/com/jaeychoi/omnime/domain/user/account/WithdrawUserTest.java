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
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalFeedback;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalReason;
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
    private final RecordingTeardown teardown = new RecordingTeardown();
    private final WithdrawUser withdrawUser = new WithdrawUser(
            users, refreshTokens, List.of(), List.of(teardown), IMMEDIATELY, Clock.fixed(NOW, ZoneOffset.UTC));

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

    /**
     * 기기 토큰·연동 자격증명 같은 <b>살아 있는 장치</b>는 기록이 아니다. 표시만 남기던 동안 그것들이
     * 전부 살아남아, 탈퇴한 사람에게 푸시가 나가고 그 계정의 OAuth 토큰이 계속 갱신됐다.
     */
    @Test
    void handsTheAccountToEveryTeardownItWasGiven() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));
        RecordingTeardown another = new RecordingTeardown();

        new WithdrawUser(
                        users,
                        refreshTokens,
                        List.of(),
                        List.of(teardown, another),
                        IMMEDIATELY,
                        Clock.fixed(NOW, ZoneOffset.UTC))
                .withdraw(user.id());

        assertThat(teardown.tornDown).containsExactly(user.id());
        assertThat(another.tornDown).containsExactly(user.id());
    }

    /**
     * <b>표시가 먼저다.</b> 정리를 먼저 하면 뒤이은 표시가 실패했을 때 멀쩡한 사용자의 기기 토큰과
     * 연동만 사라진다. 세션 폐기를 커밋 뒤로 미루는 것과 같은 이유의 순서다.
     */
    @Test
    void marksTheAccountBeforeItTearsAnythingDown() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));
        RecordingTeardown observing = new RecordingTeardown();
        observing.onTearDown = () -> assertThat(users.findById(user.id()))
                .as("정리가 도는 시점에는 이미 탈퇴 표시가 남아 있어야 한다")
                .isEmpty();

        new WithdrawUser(
                        users,
                        refreshTokens,
                        List.of(),
                        List.of(observing),
                        IMMEDIATELY,
                        Clock.fixed(NOW, ZoneOffset.UTC))
                .withdraw(user.id());

        assertThat(observing.tornDown).containsExactly(user.id());
    }

    /**
     * 한 관심사가 넘어져도 나머지는 돈다. 여기서 예외를 올리면 호출자는 탈퇴가 실패했다고 읽지만
     * 표시는 이미 커밋된 뒤라 <b>다시 부를 수도 없다</b> — 두 번째 호출은 사용자를 찾지 못한다.
     */
    @Test
    void keepsGoingWhenOneTeardownFails() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));
        WithdrawalTeardown failing = userId -> {
            throw new IllegalStateException("provider is down");
        };

        new WithdrawUser(
                        users,
                        refreshTokens,
                        List.of(),
                        List.of(failing, teardown),
                        IMMEDIATELY,
                        Clock.fixed(NOW, ZoneOffset.UTC))
                .withdraw(user.id());

        assertThat(teardown.tornDown).as("앞선 정리가 실패해도 다음 관심사는 자기 것을 놓아야 한다").containsExactly(user.id());
        assertThat(users.findById(user.id())).as("탈퇴 자체는 성공으로 끝난다").isEmpty();
    }

    /**
     * <b>막는 일은 표시 전에 한다.</b> 모임에 남아 있는 사람이 탈퇴하면 아무것도 바뀌지 않아야 한다 — 표시도, 정리도, 세션
     * 폐기도. 정리는 실패해도 넘어가는 구조라 막는 일을 거기에 둘 수 없다.
     */
    @Test
    void leavesEverythingAsItWasWhenABlockerRefuses() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));
        IssuedTokens tokens = tokenPairs.issueNewSession(user.id());
        WithdrawalBlock team = new WithdrawalBlock(UUID.randomUUID(), "주말 등산", "OWNER", "ACTIVE", 3);
        WithdrawalBlocker nothing = userId -> List.of();
        WithdrawalBlocker teams = userId -> List.of(team);
        List<Runnable> deferred = new ArrayList<>();

        assertThatThrownBy(() -> new WithdrawUser(
                                users,
                                refreshTokens,
                                List.of(nothing, teams),
                                List.of(teardown),
                                deferred::add,
                                Clock.fixed(NOW, ZoneOffset.UTC))
                        .withdraw(user.id()))
                .isInstanceOfSatisfying(WithdrawalBlockedException.class, blocked -> assertThat(blocked.blocks())
                        .containsExactly(team));

        assertThat(users.findById(user.id())).as("탈퇴 표시를 남기지 않는다").isPresent();
        assertThat(teardown.tornDown).as("정리를 돌리지 않는다").isEmpty();
        assertThat(deferred).as("세션 폐기를 걸어 두지 않는다").isEmpty();
        assertThat(refreshTokens.find(tokens.refreshToken().value())).isPresent();
    }

    @Test
    void withdrawingWithoutFeedbackLeavesNoFeedbackRow() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));

        withdrawUser.withdraw(user.id());

        assertThat(users.findById(user.id())).isEmpty();
        assertThat(users.feedbacks()).isEmpty();
    }

    @Test
    void withdrawingWithFeedbackLeavesItBesideTheMark() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));
        WithdrawalFeedback feedback = WithdrawalFeedback.of(WithdrawalReason.OTHER, "알림이 너무 많아요");

        withdrawUser.withdraw(user.id(), feedback);

        assertThat(users.findById(user.id())).isEmpty();
        assertThat(users.feedbacks())
                .singleElement()
                .isEqualTo(new InMemoryUsers.FeedbackRow(user.id(), feedback, NOW, null));
    }

    /** 막혀서 탈퇴하지 못했으면 사유도 남지 않는다 — 사유만 있고 탈퇴는 안 된 줄이 생기면 운영 콘솔의 수가 부푼다. */
    @Test
    void leavesNoFeedbackWhenABlockerRefuses() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));
        WithdrawalBlock team = new WithdrawalBlock(UUID.randomUUID(), "주말 등산", "OWNER", "ACTIVE", 3);

        assertThatThrownBy(() -> new WithdrawUser(
                                users,
                                refreshTokens,
                                List.of(userId -> List.of(team)),
                                List.of(teardown),
                                IMMEDIATELY,
                                Clock.fixed(NOW, ZoneOffset.UTC))
                        .withdraw(user.id(), WithdrawalFeedback.of(WithdrawalReason.NOT_USING, null)))
                .isInstanceOf(WithdrawalBlockedException.class);

        assertThat(users.feedbacks()).isEmpty();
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

        new WithdrawUser(
                        users,
                        refreshTokens,
                        List.of(),
                        List.of(teardown),
                        deferred::add,
                        Clock.fixed(NOW, ZoneOffset.UTC))
                .withdraw(user.id());

        assertThat(users.findById(user.id())).as("탈퇴 표시는 곧바로 남는다").isEmpty();
        assertThat(refreshTokens.find(tokens.refreshToken().value()))
                .as("커밋 전에는 폐기하지 않는다 — 롤백되면 되돌릴 수 없다")
                .isPresent();

        deferred.forEach(Runnable::run);

        assertThat(refreshTokens.find(tokens.refreshToken().value())).isEmpty();
    }

    /** 무엇을 놓았는지만 적어 두는 대역. 실제 구현이 무엇을 지우는지는 각 관심사의 시험이 본다. */
    private static final class RecordingTeardown implements WithdrawalTeardown {

        private final List<UUID> tornDown = new ArrayList<>();

        private Runnable onTearDown = () -> {};

        @Override
        public void tearDown(UUID userId) {
            onTearDown.run();
            tornDown.add(userId);
        }
    }
}
