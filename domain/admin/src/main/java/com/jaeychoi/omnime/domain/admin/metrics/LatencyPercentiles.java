package com.jaeychoi.omnime.domain.admin.metrics;

/**
 * 접수부터 종료까지 걸린 시간. 평균을 두지 않는다 — 꼬리가 긴 분포라 평균은 늘 괜찮아 보이고,
 * 사람이 겪는 것은 꼬리다.
 */
public record LatencyPercentiles(double p50Seconds, double p95Seconds) {}
