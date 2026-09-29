package com.jaeychoi.omnime.domain.admin.feature;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 기능 › 기능 사용. 묶음은 {@code memo}·{@code share}·{@code calendar_sync}·{@code course}·{@code challenge}·
 * {@code recurring_drag}·{@code search}·{@code widget}·{@code tabs}이고 {@code groups}와 그 안의 {@code items} 순서가 화면
 * 순서다. 앱 버전·기기 필터는 이벤트 항목에만 걸리고, 시험 계정 빼기는 전부에 걸린다.
 */
public record FeatureUsage(MetricWindow window, EventFilter filter, List<FeatureGroup> groups) {}
