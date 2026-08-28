package com.jaeychoi.omnime.domain.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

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
        settings.save(new NotificationSettings(user.id(), true, true, false, null));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), new NotificationSettingsUpdate(false, null, null));

        assertThat(updated.scheduleReminderEnabled()).isFalse();
        assertThat(updated.aiSuggestionEnabled()).as("주지 않은 필드는 그대로다").isTrue();
        assertThat(updated.marketingEnabled()).as("주지 않은 필드는 그대로다").isFalse();
    }

    @Test
    void startsFromDefaultsWhenNoRowExistsYet() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), new NotificationSettingsUpdate(false, null, null));

        assertThat(updated.scheduleReminderEnabled()).isFalse();
        assertThat(updated.aiSuggestionEnabled()).isTrue();
        assertThat(updated.marketingEnabled()).isFalse();
    }

    @Test
    void recordsTheAgreedAtTimestampWhenMarketingTurnsOn() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(new NotificationSettings(user.id(), true, true, false, null));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), new NotificationSettingsUpdate(null, null, true));

        assertThat(updated.marketingEnabled()).isTrue();
        assertThat(updated.marketingAgreedAt()).isEqualTo(FIXED_NOW);
    }

    @Test
    void clearsTheAgreedAtTimestampWhenMarketingTurnsOff() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(new NotificationSettings(user.id(), true, true, true, Instant.parse("2026-01-01T00:00:00Z")));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), new NotificationSettingsUpdate(null, null, false));

        assertThat(updated.marketingEnabled()).isFalse();
        assertThat(updated.marketingAgreedAt()).isNull();
    }

    @Test
    void keepsTheAgreedAtTimestampWhenMarketingStaysOn() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        Instant agreedAt = Instant.parse("2026-01-01T00:00:00Z");
        settings.save(new NotificationSettings(user.id(), true, true, true, agreedAt));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), new NotificationSettingsUpdate(null, null, true));

        assertThat(updated.marketingAgreedAt()).isEqualTo(agreedAt);
    }

    @Test
    void failsWhenTheUserDoesNotExist() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() ->
                        updateNotificationSettings.update(gone, new NotificationSettingsUpdate(false, null, null)))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());
    }
}
