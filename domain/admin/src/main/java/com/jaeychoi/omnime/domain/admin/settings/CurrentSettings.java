package com.jaeychoi.omnime.domain.admin.settings;

import java.util.List;

/** 지금 무엇을 쓰고 있나. 뜻은 {@link GetBehaviorSettings}에 있다. */
public record CurrentSettings(
        List<ValueUsers> themes, List<ValueUsers> automationModes, List<NotificationPreference> notifications) {}
