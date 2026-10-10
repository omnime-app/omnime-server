package com.jaeychoi.omnime.domain.user.auth.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidRestoreTokenException;
import com.jaeychoi.omnime.domain.user.auth.model.AccessToken;
import com.jaeychoi.omnime.domain.user.auth.model.SignInResult;
import com.jaeychoi.omnime.domain.user.auth.port.RestoreTokenService;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.domain.user.notification.InMemoryNotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalFeedback;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalReason;

class RestoreWithdrawnUserTest {

    private static final Instant NOW = Instant.parse("2026-02-01T00:00:00Z");
    private static final Duration GRACE = Duration.ofDays(30);

    private final User user = User.create("복구할사람", ZoneId.of("Asia/Seoul"));
    private final InMemoryUsers users = InMemoryUsers.with(user);
    private final InMemoryNotificationSettings notificationSettings = new InMemoryNotificationSettings();
    private final TokenIssuer tokenIssuer =
            userId -> new AccessToken("access-for-" + userId, Instant.parse("2026-02-01T00:30:00Z"));
    private final TokenPairIssuer tokenPairs = new TokenPairIssuer(tokenIssuer, new InMemoryRefreshTokens());
    private final FakeRestoreTokens restoreTokens = new FakeRestoreTokens();
    private final RestoreWithdrawnUser restore = new RestoreWithdrawnUser(
            restoreTokens, users, notificationSettings, tokenPairs, GRACE, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void restoresAWithdrawnAccountWithinTheGracePeriod() {
        withdraw(NOW.minus(Duration.ofDays(10)));

        SignInResult.SignedIn signedIn = restore.restore(restoreTokens.issue(user.id()));

        assertThat(signedIn.user().id()).isEqualTo(user.id());
        assertThat(signedIn.tokens().accessToken().value()).isEqualTo("access-for-" + user.id());
        assertThat(users.findById(user.id())).isPresent();
    }

    /** 탈퇴 정리가 끈 알림을 되살린다. 광고성 푸시는 사용자가 다시 켜기 전에는 꺼진 채다. */
    @Test
    void turnsTheNotificationsBackOnExceptMarketing() {
        withdraw(NOW.minus(Duration.ofDays(10)));

        restore.restore(restoreTokens.issue(user.id()));

        NotificationSettings settings =
                notificationSettings.findByUserId(user.id()).orElseThrow();
        assertThat(settings.pushEnabled()).isTrue();
        assertThat(settings.requestedAnalysisEnabled()).isTrue();
        assertThat(settings.eventReminderEnabled()).isTrue();
        assertThat(settings.heldRequestEnabled()).isTrue();
        assertThat(settings.marketingPushEnabled()).isFalse();
    }

    /** 복구해도 사유 줄은 지우지 않고 복구 시각만 적는다 — 떠나려다 돌아온 사람도 읽을 거리다. */
    @Test
    void stampsTheRestoreOnTheWithdrawalFeedback() {
        Instant withdrawnAt = NOW.minus(Duration.ofDays(10));
        notificationSettings.save(NotificationSettings.defaults(user.id()));
        WithdrawalFeedback feedback = WithdrawalFeedback.of(WithdrawalReason.INCONVENIENT, null);
        users.softDeleteById(user.id(), withdrawnAt, feedback);

        restore.restore(restoreTokens.issue(user.id()));

        assertThat(users.feedbacks())
                .singleElement()
                .isEqualTo(new InMemoryUsers.FeedbackRow(user.id(), feedback, withdrawnAt, NOW));
    }

    @Test
    void refusesOnceTheGracePeriodIsOver() {
        withdraw(NOW.minus(GRACE).minus(Duration.ofDays(1)));

        assertThatThrownBy(() -> restore.restore(restoreTokens.issue(user.id())))
                .isInstanceOf(InvalidRestoreTokenException.class);
        assertThat(users.findById(user.id())).isEmpty();
    }

    @Test
    void refusesAnAccountThatWasAlreadyAnonymized() {
        withdraw(NOW.minus(Duration.ofDays(10)));
        users.markAnonymized(user.id());

        assertThatThrownBy(() -> restore.restore(restoreTokens.issue(user.id())))
                .isInstanceOf(InvalidRestoreTokenException.class);
    }

    @Test
    void refusesAnAccountThatIsNotWithdrawn() {
        assertThatThrownBy(() -> restore.restore(restoreTokens.issue(user.id())))
                .isInstanceOf(InvalidRestoreTokenException.class);
    }

    @Test
    void refusesATokenItDidNotIssue() {
        withdraw(NOW.minus(Duration.ofDays(10)));

        assertThatThrownBy(() -> restore.restore("forged")).isInstanceOf(InvalidRestoreTokenException.class);
        assertThat(users.findById(user.id())).isEmpty();
    }

    private void withdraw(Instant withdrawnAt) {
        notificationSettings.save(NotificationSettings.defaults(user.id()));
        notificationSettings.apply(NotificationSettings.defaults(user.id()).silencing());
        users.softDeleteById(user.id(), withdrawnAt);
    }

    private static final class FakeRestoreTokens implements RestoreTokenService {

        private static final String PREFIX = "restore-";

        @Override
        public String issue(UUID userId) {
            return PREFIX + userId;
        }

        @Override
        public UUID verify(String restoreToken) {
            if (!restoreToken.startsWith(PREFIX)) {
                throw new InvalidRestoreTokenException("알 수 없는 복구 토큰이다");
            }
            return UUID.fromString(restoreToken.substring(PREFIX.length()));
        }
    }
}
