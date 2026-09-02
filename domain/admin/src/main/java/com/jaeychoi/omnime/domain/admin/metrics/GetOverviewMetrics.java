package com.jaeychoi.omnime.domain.admin.metrics;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetOverviewMetrics {

    /**
     * 밀렸다고 볼 문턱. 복구 스윕이 1분마다 도는 것을 감안해 넉넉히 잡는다 — 문턱이 짧으면 정상
     * 대기가 경보로 보이고, 경보가 늘 켜져 있으면 아무도 보지 않는다.
     */
    private static final Duration PENDING_OVERDUE = Duration.ofMinutes(5);

    private static final Duration RUNNING_OVERDUE = Duration.ofMinutes(10);

    private final OverviewMetricsRepository metrics;
    private final Clock clock;

    public OverviewMetrics of(MetricWindow window) {
        Instant now = clock.instant();
        MetricWindow previous = window.previous();

        return new OverviewMetrics(
                now,
                window,
                new CountDelta(metrics.countSignups(window), metrics.countSignups(previous)),
                new CountDelta(metrics.countSchedulesCreated(window), metrics.countSchedulesCreated(previous)),
                metrics.countJobsByStatus(window),
                metrics.countPendingOlderThan(now.minus(PENDING_OVERDUE)),
                metrics.countRunningStartedBefore(now.minus(RUNNING_OVERDUE)),
                metrics.countOpenInquiries(),
                metrics.countJobsByHour(window));
    }
}
