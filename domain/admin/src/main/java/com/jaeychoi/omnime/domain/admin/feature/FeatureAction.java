package com.jaeychoi.omnime.domain.admin.feature;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.FunnelBreakdown;

/** 기능 이벤트 하나의 고유 사용자·이벤트 수와, 서버가 정한 속성 키로 쪼갠 것. */
public record FeatureAction(String name, long users, long events, List<FunnelBreakdown> breakdowns) {}
