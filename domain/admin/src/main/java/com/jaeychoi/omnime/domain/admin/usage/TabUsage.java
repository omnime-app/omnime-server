package com.jaeychoi.omnime.domain.admin.usage;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 탭별 조회·머문 시간과, 앱을 열고 처음 본 탭. */
public record TabUsage(MetricWindow window, EventFilter filter, List<TabStat> tabs, List<FunnelValueCount> firstTabs) {}
