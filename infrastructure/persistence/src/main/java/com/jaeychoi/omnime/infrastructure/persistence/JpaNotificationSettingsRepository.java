package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.NotificationSettings;
import com.jaeychoi.omnime.domain.user.NotificationSettingsRepository;

final class JpaNotificationSettingsRepository implements NotificationSettingsRepository {

    private final NotificationSettingsJpaRepository notificationSettings;

    JpaNotificationSettingsRepository(NotificationSettingsJpaRepository notificationSettings) {
        this.notificationSettings = notificationSettings;
    }

    @Override
    public Optional<NotificationSettings> findByUserId(UUID userId) {
        return notificationSettings.findById(userId).map(NotificationSettingsEntity::toDomain);
    }

    @Override
    public NotificationSettings save(NotificationSettings settings) {
        return notificationSettings
                .saveAndFlush(NotificationSettingsEntity.from(settings))
                .toDomain();
    }
}
