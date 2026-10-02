package com.jaeychoi.omnime.domain.admin.settings;

/** 설정에서 들어간 항목 하나({@code settings_item_opened.item}) — 들어간 횟수와 사람. */
public record OpenedSettingsItem(String item, long users, long count) {}
