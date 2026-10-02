package com.jaeychoi.omnime.domain.admin.settings;

/** 바꾼 설정 하나 — 바꾼 횟수와 사람. 키 목록은 {@link GetBehaviorSettings}에 있다. */
public record ChangedSetting(String key, long users, long count) {}
