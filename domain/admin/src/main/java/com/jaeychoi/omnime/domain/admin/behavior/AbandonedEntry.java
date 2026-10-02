package com.jaeychoi.omnime.domain.admin.behavior;

/** AI 화면을 열고 보내지 않고 닫은 것, 들어온 곳 하나에 대해. {@code count}는 닫은 횟수, {@code users}는 그 사람 수다. */
public record AbandonedEntry(String entry, long users, long count) {}
