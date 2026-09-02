package com.jaeychoi.omnime.domain.admin.metrics;

import java.time.Instant;
import java.util.List;

/**
 * "지금 정상인가"에 답하는 한 묶음.
 *
 * <p>{@code stuckPending}·{@code stuckRunning}이 이 화면의 핵심이다. 나머지는 추세지만 이 둘은
 * 지금 사람이 손대야 하는 것이라, 0이 아니면 화면 맨 위로 올라간다.
 */
public record OverviewMetrics(
        Instant generatedAt,
        MetricWindow window,
        CountDelta signups,
        CountDelta schedulesCreated,
        List<LabelCount> jobsByStatus,
        long stuckPending,
        long stuckRunning,
        long openInquiries,
        List<LabelCount> jobsByHour) {}
