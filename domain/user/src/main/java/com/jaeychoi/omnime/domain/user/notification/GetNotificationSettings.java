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

    /**
     * 조회지만 쓰기를 한 번 한다. <b>조회했는지 먼저 보고 없으면 만드는 것이 아니라</b> "없으면 만들고
     * 있으면 그대로 둬라"를 한 문장으로 보낸다 — 앱이 화면 둘에서 동시에 설정을 읽는 것은 흔한 일이고,
     * 나눠서 하면 그중 하나가 기본키 충돌로 죽는다.
     */
    public NotificationSettings settingsFor(UUID userId) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        return settings.apply(NotificationSettingsPatch.creating(NotificationSettings.defaults(userId)));
    }
}
