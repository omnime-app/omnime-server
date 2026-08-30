package com.jaeychoi.omnime.domain.user.automation;

import java.util.UUID;

import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.account.UserRepository;

import lombok.RequiredArgsConstructor;

/** 자동화 설정 부분 변경. 설정 행이 아직 없으면(최초 변경) 기본값에서 시작해 변경분을 적용한다. */
@RequiredArgsConstructor
public class UpdateAutomationSettings {

    private final UserRepository users;
    private final AutomationSettingsRepository settings;

    public AutomationSettings update(UUID userId, AutomationSettingsUpdate update) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        AutomationSettings current = settings.findByUserId(userId).orElseGet(() -> AutomationSettings.defaults(userId));
        return settings.save(current.applying(update));
    }
}
