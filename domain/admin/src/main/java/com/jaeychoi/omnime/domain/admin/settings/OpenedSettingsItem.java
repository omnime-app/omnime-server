package com.jaeychoi.omnime.domain.admin.settings;

/** 설정에서 들어간 항목 하나({@code screen_viewed.screen}의 {@code settings_} 뒤) — 들어간 횟수와 사람. */
public record OpenedSettingsItem(String item, long users, long count) {}
