package com.jaeychoi.omnime.domain.user.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 탈퇴 정리 중에 이 관심사만 행을 지우지 않는다. 무엇을 남기고 무엇을 내리는지가 법적 판단이라
 * 여기서 못 박는다.
 */
class NotificationSettingsWithdrawalTeardownTest {

    private static final Instant AGREED_AT = Instant.parse("2026-03-01T00:00:00Z");

    private final InMemoryNotificationSettings settings = new InMemoryNotificationSettings();
    private final NotificationSettingsWithdrawalTeardown teardown =
            new NotificationSettingsWithdrawalTeardown(settings);

    @Test
    void turnsEverySwitchOff() {
        UUID userId = UUID.randomUUID();
        settings.save(NotificationSettings.defaults(userId));

        teardown.tearDown(userId);

        NotificationSettings stored = settings.findByUserId(userId).orElseThrow();
        assertThat(stored.pushEnabled()).isFalse();
        assertThat(stored.connectedSourceEnabled()).isFalse();
        assertThat(stored.requestedAnalysisEnabled()).isFalse();
        assertThat(stored.eventReminderEnabled()).isFalse();
        assertThat(stored.heldRequestEnabled()).isFalse();
        assertThat(stored.marketingPushEnabled()).isFalse();
        assertThat(stored.teamEnabled()).isFalse();
    }

    /**
     * {@code marketingAgreedAt}은 설정이 아니라 <b>광고성 정보 수신에 동의했다는 증거</b>다.
     * 정보통신망법상 남겨야 하는 것이 그 시각이라, 행째로 지우면 동의한 적이 있다는 사실이 사라진다.
     */
    @Test
    void keepsTheRowSoTheMarketingConsentSurvives() {
        UUID userId = UUID.randomUUID();
        settings.save(NotificationSettings.of(userId, true, AGREED_AT));

        teardown.tearDown(userId);

        assertThat(settings.findByUserId(userId))
                .as("행을 지우면 동의 시각도 함께 사라진다")
                .isPresent()
                .get()
                .extracting(NotificationSettings::marketingAgreedAt)
                .isEqualTo(AGREED_AT);
    }

    /** 내릴 스위치도 지킬 동의 시각도 없다. 여기서 행을 만들면 탈퇴가 없던 설정을 새로 만드는 꼴이다. */
    @Test
    void makesNoRowForAUserWhoNeverHadOne() {
        UUID userId = UUID.randomUUID();

        assertThatCode(() -> teardown.tearDown(userId)).doesNotThrowAnyException();

        assertThat(settings.findByUserId(userId)).isEmpty();
    }
}
