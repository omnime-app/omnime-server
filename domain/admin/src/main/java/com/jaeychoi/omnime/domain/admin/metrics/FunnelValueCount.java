package com.jaeychoi.omnime.domain.admin.metrics;

/** 속성 값 하나가 몇 사람에게 몇 번 일어났는지. */
public record FunnelValueCount(String value, long users, long events) {}
