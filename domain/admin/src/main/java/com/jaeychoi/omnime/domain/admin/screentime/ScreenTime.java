package com.jaeychoi.omnime.domain.admin.screentime;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 사용 행동 › 화면 머문 시간. 뜻은 {@link GetScreenTime}에 있다. */
public record ScreenTime(
        MetricWindow window,
        EventFilter filter,
        Optional<Instant> measuredSince,
        ScreenTimeSummary summary,
        List<TabTime> tabs,
        List<SessionLengthBucket> sessionLengthHistogram,
        List<TabDay> daily,
        List<TabTransition> transitions) {}
