package com.jaeychoi.omnime.domain.user.notification;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 사용자당 한 벌만 남는 알림 설정. 실제 어댑터처럼 저장이 이전 값을 덮어쓴다. */
public final class InMemoryNotificationSettings implements NotificationSettingsRepository {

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
