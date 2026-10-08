package com.jaeychoi.omnime.domain.admin.report;

import java.time.Clock;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/** 분석 › 모임의 신고·차단 판 — 얼마나 신고되고 얼마나 빨리 처리하나. */
@RequiredArgsConstructor
public class GetModerationStats {

    private final ModerationStatsRepository stats;
    private final Clock clock;

    public ModerationStats of(MetricWindow window) {
        return stats.count(window, clock.instant());
    }
}
