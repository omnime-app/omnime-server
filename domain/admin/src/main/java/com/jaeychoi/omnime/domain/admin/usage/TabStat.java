package com.jaeychoi.omnime.domain.admin.usage;

/**
 * 탭 하나의 조회와 머문 시간.
 *
 * <p>머문 시간은 <b>다음 {@code tab_viewed}가 싣고 오는 {@code prev_seconds}</b>를 그 {@code prev_tab}에 붙인
 * 것이다 — 탭을 떠날 때에야 머문 시간이 정해지기 때문이다. 그래서 앱을 닫으며 끝난 체류는 빠지고,
 * {@code timedViews}가 그 표본 수다. 꼬리가 길어 중앙값을 함께 준다.
 */
public record TabStat(String tab, long views, long users, long timedViews, double avgSeconds, double medianSeconds) {}
