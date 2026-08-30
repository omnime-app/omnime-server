package com.jaeychoi.omnime.domain.user.notification;

/** 부분 변경 요청. {@code null} 필드는 값을 그대로 둔다는 뜻이다. */
public record NotificationSettingsUpdate(Boolean pushEnabled, Boolean marketingEnabled) {}
