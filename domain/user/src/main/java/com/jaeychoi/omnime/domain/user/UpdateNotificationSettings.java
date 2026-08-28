package com.jaeychoi.omnime.domain.user;

import java.time.Clock;
import java.util.UUID;

/**
 * 알림 설정 부분 변경. 설정 행이 아직 없으면(최초 변경) 기본값에서 시작해 변경분을 적용한다.
 *
 * <p>시각은 {@link Clock}을 주입받아 얻는다. 도메인이 직접 {@code Instant.now()}를 부르면 테스트에서
 * 결과를 고정할 수 없다.
 */
public class UpdateNotificationSettings {

    private final UserRepository users;
    private final NotificationSettingsRepository settings;
    private final Clock clock;

    public UpdateNotificationSettings(UserRepository users, NotificationSettingsRepository settings, Clock clock) {
        this.users = users;
        this.settings = settings;
        this.clock = clock;
    }

    public NotificationSettings update(UUID userId, NotificationSettingsUpdate update) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        NotificationSettings current =
                settings.findByUserId(userId).orElseGet(() -> NotificationSettings.defaults(userId));
        return settings.save(current.applying(update, clock.instant()));
    }
}
