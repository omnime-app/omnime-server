package com.jaeychoi.omnime.domain.admin.feature;

import java.util.List;

/** 기능 선택의 항목 하나를 펼친 것. {@code daily}는 기간의 모든 UTC 날짜, {@code breakdowns}는 서버가 정한 속성만이다. */
public record BehaviorFeatureDetail(
        String key, long users, long count, List<FeatureDay> daily, List<PropBreakdown> breakdowns) {}
