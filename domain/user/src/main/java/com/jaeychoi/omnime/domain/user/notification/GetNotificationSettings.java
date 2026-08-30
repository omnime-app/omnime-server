package com.jaeychoi.omnime.domain.user.notification;

import java.util.UUID;

import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.account.UserRepository;

import lombok.RequiredArgsConstructor;

/** 설정 행은 최초 조회 시 없으면 기본값으로 만들어 저장한다(lazy). 회원가입 플로우는 건드리지 않는다. */
@RequiredArgsConstructor
public class GetNotificationSettings {

    private final UserRepository users;
    private final NotificationSettingsRepository settings;

    public NotificationSettings settingsFor(UUID userId) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        return settings.findByUserId(userId).orElseGet(() -> settings.save(NotificationSettings.defaults(userId)));
    }
}
