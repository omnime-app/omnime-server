package com.jaeychoi.omnime.domain.user.notification;

import java.util.Optional;
import java.util.UUID;

public interface NotificationSettingsRepository {

    Optional<NotificationSettings> findByUserId(UUID userId);

    /** 최초 설정이든 변경이든 이 메서드 하나로 저장한다(upsert). */
    NotificationSettings save(NotificationSettings settings);
}
