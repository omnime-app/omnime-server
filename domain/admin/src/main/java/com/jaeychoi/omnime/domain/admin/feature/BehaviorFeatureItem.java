package com.jaeychoi.omnime.domain.admin.feature;

/**
 * 기능 선택의 한 줄. {@code count}는 건수(이벤트면 이벤트 수), {@code users}는 그것을 한 사람 수, {@code userShare}는
 * {@code users / activeUsers}다. 서버 기록 항목은 앱 버전·기기 필터가 걸리지 않으므로 그 필터를 건 화면에서는 1을 넘을 수 있다.
 */
public record BehaviorFeatureItem(String key, String group, String source, long users, long count, double userShare) {}
