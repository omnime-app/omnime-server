package com.jaeychoi.omnime.domain.admin.catalog;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.feature.FeatureDay;
import com.jaeychoi.omnime.domain.admin.feature.PropBreakdown;

/**
 * 이벤트 하나를 기간 안에서 본 것 — 보낸 사람 수, 건수, 기간의 모든 UTC 날짜(빈 날은 0), 그리고 요청했으면 속성 하나로 나눈 것({@code
 * breakdown}, 요청하지 않았으면 null).
 */
public record EventExploration(String name, long users, long count, List<FeatureDay> daily, PropBreakdown breakdown) {

    public EventExploration {
        daily = List.copyOf(daily);
    }
}
