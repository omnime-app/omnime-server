package com.jaeychoi.omnime.domain.admin.usage;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 탭별 조회·머문 시간과, 앱을 열고 처음 본 탭, 그리고 탭을 본 화면 모양({@code narrow}·{@code wide}).
 * 화면 모양을 보내기 전 빌드의 조회는 {@code layouts}에 잡히지 않는다.
 */
public record TabUsage(
        MetricWindow window,
        EventFilter filter,
        List<TabStat> tabs,
        List<FunnelValueCount> firstTabs,
        List<FunnelValueCount> layouts) {}
