package com.jaeychoi.omnime.domain.admin.metrics;

/** 이번 구간과 직전 구간. 델타 계산은 화면이 아니라 여기서 끝낸다. */
public record CountDelta(long current, long previous) {}
