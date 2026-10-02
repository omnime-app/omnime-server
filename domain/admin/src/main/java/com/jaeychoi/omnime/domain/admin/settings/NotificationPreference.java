package com.jaeychoi.omnime.domain.admin.settings;

/** 알림 종류 하나 — 알림 설정 행이 있는 사람({@code users}) 가운데 켜 둔 사람({@code enabledUsers}). */
public record NotificationPreference(String key, long enabledUsers, long users) {}
