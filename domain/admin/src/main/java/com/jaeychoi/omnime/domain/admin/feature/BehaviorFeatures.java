package com.jaeychoi.omnime.domain.admin.feature;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 사용 행동 › 기능 선택. {@code items}는 사람 수가 많은 순이다. 뜻은 {@link GetBehaviorFeatures}에 있다. */
public record BehaviorFeatures(
        MetricWindow window,
        EventFilter filter,
        Optional<Instant> measuredSince,
        long activeUsers,
        List<BehaviorFeatureItem> items) {}
