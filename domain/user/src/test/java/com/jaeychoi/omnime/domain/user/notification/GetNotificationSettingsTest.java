package com.jaeychoi.omnime.domain.user.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.auth.usecase.SocialSignInTest;

class GetNotificationSettingsTest {

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final InMemoryNotificationSettings settings = new InMemoryNotificationSettings();
    private final GetNotificationSettings getNotificationSettings = new GetNotificationSettings(users, settings);

    @Test
    void createsDefaultsOnFirstLookupAndPersistsThem() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        NotificationSettings result = getNotificationSettings.settingsFor(user.id());

        assertThat(result.pushEnabled()).isTrue();
        assertThat(result.marketingEnabled()).isFalse();
        assertThat(result.marketingAgreedAt()).isNull();
        assertThat(settings.findByUserId(user.id())).contains(result);
    }

    @Test
    void returnsTheStoredSettingsWhenTheyAlreadyExist() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        NotificationSettings stored = new NotificationSettings(user.id(), false, null);
        settings.save(stored);

        assertThat(getNotificationSettings.settingsFor(user.id())).isEqualTo(stored);
    }

    @Test
    void failsWhenTheUserDoesNotExist() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> getNotificationSettings.settingsFor(gone))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());
        assertThat(settings.findByUserId(gone)).isEmpty();
    }
}
