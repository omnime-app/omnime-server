package com.jaeychoi.omnime.domain.admin.report;

import java.time.Instant;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 신고·차단 현황을 신고·차단 표에서 센다. */
public interface ModerationStatsRepository {

    ModerationStats count(MetricWindow window, Instant now);
}
