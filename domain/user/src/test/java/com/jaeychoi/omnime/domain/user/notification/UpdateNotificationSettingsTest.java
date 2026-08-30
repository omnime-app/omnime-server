package com.jaeychoi.omnime.domain.user.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.auth.usecase.SocialSignInTest;

class UpdateNotificationSettingsTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-08-29T00:00:00Z");

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final InMemoryNotificationSettings settings = new InMemoryNotificationSettings();
    private final Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    private final UpdateNotificationSettings updateNotificationSettings =
            new UpdateNotificationSettings(users, settings, clock);

    @Test
    void changesOnlyTheFieldsGivenInTheRequest() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(new NotificationSettings(user.id(), true, Instant.parse("2026-01-01T00:00:00Z")));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), new NotificationSettingsUpdate(false, null));

        assertThat(updated.pushEnabled()).isFalse();
        assertThat(updated.marketingAgreedAt()).as("주지 않은 필드는 그대로다").isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void startsFromDefaultsWhenNoRowExistsYet() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), new NotificationSettingsUpdate(false, null));

        assertThat(updated.pushEnabled()).isFalse();
        assertThat(updated.marketingAgreedAt()).isNull();
    }

    @Test
    void recordsTheAgreedAtTimestampWhenMarketingTurnsOn() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(new NotificationSettings(user.id(), true, null));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), new NotificationSettingsUpdate(null, true));

        assertThat(updated.marketingEnabled()).isTrue();
        assertThat(updated.marketingAgreedAt()).isEqualTo(FIXED_NOW);
    }

    @Test
    void clearsTheAgreedAtTimestampWhenMarketingTurnsOff() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(new NotificationSettings(user.id(), true, Instant.parse("2026-01-01T00:00:00Z")));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), new NotificationSettingsUpdate(null, false));

        assertThat(updated.marketingEnabled()).isFalse();
        assertThat(updated.marketingAgreedAt()).isNull();
    }

    @Test
    void keepsTheAgreedAtTimestampWhenMarketingStaysOn() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        Instant agreedAt = Instant.parse("2026-01-01T00:00:00Z");
        settings.save(new NotificationSettings(user.id(), true, agreedAt));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), new NotificationSettingsUpdate(null, true));

        assertThat(updated.marketingAgreedAt()).isEqualTo(agreedAt);
    }

    @Test
    void marketingIsOnExactlyWhenTheAgreedAtTimestampIsSet() {
        UUID userId = UUID.randomUUID();

        assertThat(new NotificationSettings(userId, true, FIXED_NOW).marketingEnabled())
                .isTrue();
        assertThat(new NotificationSettings(userId, true, null).marketingEnabled())
                .as("수신 여부와 동의 시각이 어긋날 수 있는 표현 자체가 없어야 한다")
                .isFalse();
    }

    @Test
    void failsWhenTheUserDoesNotExist() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> updateNotificationSettings.update(gone, new NotificationSettingsUpdate(false, null)))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());
    }
}
