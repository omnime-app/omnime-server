package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaNotificationSettingsRepository implements NotificationSettingsRepository {

    private final NotificationSettingsJpaRepository notificationSettings;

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
