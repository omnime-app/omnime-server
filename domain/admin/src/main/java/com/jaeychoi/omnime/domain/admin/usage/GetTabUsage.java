package com.jaeychoi.omnime.domain.admin.usage;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 탭 사용. 화면 모양({@code layout}) 분해는 퍼널과 같은 포트로 센다 — 같은 이벤트를 두 질의가 다르게 세면
 * 두 화면의 숫자가 어긋난다.
 */
@RequiredArgsConstructor
public class GetTabUsage {

    private final UsageMetricsRepository metrics;
    private final FunnelRepository events;

    public TabUsage of(MetricWindow window, EventFilter filter) {
        return new TabUsage(
                window,
                filter,
                metrics.tabViews(window, filter),
                metrics.firstTabsAfterForeground(window, filter),
                events.breakDownBy("tab_viewed", "layout", window, filter));
    }
}
