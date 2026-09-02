package com.jaeychoi.omnime.domain.admin.metrics;

/**
 * 선별 점수 히스토그램 한 칸. 통과와 탈락을 같은 칸에서 함께 센다 — 겹치는 구간이 어디인지가
 * 임계값을 옮길 근거이고, 둘을 따로 그리면 그 겹침이 보이지 않는다.
 */
public record ScoreBucket(double lowerBound, long accepted, long rejected) {}
