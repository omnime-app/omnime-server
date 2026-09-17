package com.jaeychoi.omnime.domain.admin.usage;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetTabUsage {

    private final UsageMetricsRepository metrics;

    public TabUsage of(MetricWindow window, EventFilter filter) {
        return new TabUsage(
                window, filter, metrics.tabViews(window, filter), metrics.firstTabsAfterForeground(window, filter));
    }
}
