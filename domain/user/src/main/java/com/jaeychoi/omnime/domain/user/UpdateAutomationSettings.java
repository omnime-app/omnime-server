package com.jaeychoi.omnime.domain.user;

import java.util.UUID;

/** 자동화 설정 부분 변경. 설정 행이 아직 없으면(최초 변경) 기본값에서 시작해 변경분을 적용한다. */
public class UpdateAutomationSettings {

    private final UserRepository users;
    private final AutomationSettingsRepository settings;

    public UpdateAutomationSettings(UserRepository users, AutomationSettingsRepository settings) {
        this.users = users;
        this.settings = settings;
    }

    public AutomationSettings update(UUID userId, AutomationSettingsUpdate update) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        AutomationSettings current = settings.findByUserId(userId).orElseGet(() -> AutomationSettings.defaults(userId));
        return settings.save(current.applying(update));
    }
}
