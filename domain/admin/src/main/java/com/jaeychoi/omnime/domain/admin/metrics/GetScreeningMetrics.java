package com.jaeychoi.omnime.domain.admin.metrics;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetScreeningMetrics {

    private final ScreeningMetricsRepository metrics;

    public ScreeningMetrics of(MetricWindow window) {
        return new ScreeningMetrics(
                window,
                metrics.countsByStatus(window),
                metrics.scoreHistogram(window),
                metrics.wastedRate(window),
                metrics.countsByEmbeddingModel(window));
    }
}
