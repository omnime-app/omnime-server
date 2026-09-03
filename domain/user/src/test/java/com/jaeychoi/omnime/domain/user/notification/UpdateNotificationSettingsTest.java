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
        settings.save(NotificationSettings.of(user.id(), true, Instant.parse("2026-01-01T00:00:00Z")));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), NotificationSettingsUpdate.pushOnly(false));

        assertThat(updated.pushEnabled()).isFalse();
        assertThat(updated.marketingAgreedAt()).as("주지 않은 필드는 그대로다").isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
    }

    /** 갈래 하나를 끄는 것이 나머지를 건드리면, 스위치 하나를 누른 사용자가 여러 개를 잃는다. */
    @Test
    void turnsOffOneCategoryWithoutTouchingTheOthers() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        NotificationSettings updated = updateNotificationSettings.update(
                user.id(), new NotificationSettingsUpdate(null, false, null, null, null, null));

        assertThat(updated.connectedSourceEnabled()).isFalse();
        assertThat(updated.requestedAnalysisEnabled()).isTrue();
        assertThat(updated.eventReminderEnabled()).isTrue();
        assertThat(updated.heldRequestEnabled()).isTrue();
        assertThat(updated.pushEnabled()).as("마스터는 갈래를 끈다고 함께 꺼지지 않는다").isTrue();
    }

    /**
     * 마스터를 껐다 켜면 갈래 선택이 그대로 돌아와야 한다. 켤 때 전부 켜지면, 잠깐 조용히 있으려고
     * 끈 사용자가 예전에 꺼 둔 알림까지 다시 받게 된다.
     */
    @Test
    void remembersCategoryChoicesWhileTheMasterSwitchIsOff() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(new NotificationSettings(user.id(), true, false, true, true, true, null));

        updateNotificationSettings.update(user.id(), NotificationSettingsUpdate.pushOnly(false));
        NotificationSettings back =
                updateNotificationSettings.update(user.id(), NotificationSettingsUpdate.pushOnly(true));

        assertThat(back.pushEnabled()).isTrue();
        assertThat(back.connectedSourceEnabled()).isFalse();
    }

    @Test
    void startsFromDefaultsWhenNoRowExistsYet() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), NotificationSettingsUpdate.pushOnly(false));

        assertThat(updated.pushEnabled()).isFalse();
        assertThat(updated.marketingAgreedAt()).isNull();
    }

    @Test
    void recordsTheAgreedAtTimestampWhenMarketingTurnsOn() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(NotificationSettings.of(user.id(), true, null));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), NotificationSettingsUpdate.marketingOnly(true));

        assertThat(updated.marketingEnabled()).isTrue();
        assertThat(updated.marketingAgreedAt()).isEqualTo(FIXED_NOW);
    }

    @Test
    void clearsTheAgreedAtTimestampWhenMarketingTurnsOff() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(NotificationSettings.of(user.id(), true, Instant.parse("2026-01-01T00:00:00Z")));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), NotificationSettingsUpdate.marketingOnly(false));

        assertThat(updated.marketingEnabled()).isFalse();
        assertThat(updated.marketingAgreedAt()).isNull();
    }

    @Test
    void keepsTheAgreedAtTimestampWhenMarketingStaysOn() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        Instant agreedAt = Instant.parse("2026-01-01T00:00:00Z");
        settings.save(NotificationSettings.of(user.id(), true, agreedAt));

        NotificationSettings updated =
                updateNotificationSettings.update(user.id(), NotificationSettingsUpdate.marketingOnly(true));

        assertThat(updated.marketingAgreedAt()).isEqualTo(agreedAt);
    }

    @Test
    void marketingIsOnExactlyWhenTheAgreedAtTimestampIsSet() {
        UUID userId = UUID.randomUUID();

        assertThat(NotificationSettings.of(userId, true, FIXED_NOW).marketingEnabled())
                .isTrue();
        assertThat(NotificationSettings.of(userId, true, null).marketingEnabled())
                .as("수신 여부와 동의 시각이 어긋날 수 있는 표현 자체가 없어야 한다")
                .isFalse();
    }

    @Test
    void failsWhenTheUserDoesNotExist() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> updateNotificationSettings.update(gone, NotificationSettingsUpdate.pushOnly(false)))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());
    }
}
