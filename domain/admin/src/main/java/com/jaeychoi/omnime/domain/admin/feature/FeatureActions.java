package com.jaeychoi.omnime.domain.admin.feature;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 기능별 행동. {@code groups}와 그 안의 {@code actions} 순서가 화면 순서다. */
public record FeatureActions(MetricWindow window, EventFilter filter, List<FeatureActionGroup> groups) {}
