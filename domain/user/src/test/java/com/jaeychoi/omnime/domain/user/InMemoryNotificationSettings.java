package com.jaeychoi.omnime.domain.user;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * {@link GetNotificationSettingsTest}, {@link UpdateNotificationSettingsTest}, {@link RecordConsentsTest}가
 * 함께 쓰는 인메모리 더블.
 */
final class InMemoryNotificationSettings implements NotificationSettingsRepository {

    private final Map<UUID, NotificationSettings> stored = new HashMap<>();

    @Override
    public Optional<NotificationSettings> findByUserId(UUID userId) {
        return Optional.ofNullable(stored.get(userId));
    }

    @Override
    public NotificationSettings save(NotificationSettings settings) {
        stored.put(settings.userId(), settings);
        return settings;
    }
}
