package com.jaeychoi.omnime.domain.admin.metrics;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetInterpretationQuality {

    private final InterpretationQualityRepository metrics;

    public InterpretationQuality of(MetricWindow window) {
        return new InterpretationQuality(
                window,
                metrics.outcomesBySource(window),
                metrics.confidenceHistogram(window),
                metrics.reviewReasons(window),
                metrics.latency(window),
                metrics.retryRate(window),
                metrics.truncatedRate(window),
                metrics.outcomesByModel(window),
                metrics.outcomesByKind(window));
    }
}
