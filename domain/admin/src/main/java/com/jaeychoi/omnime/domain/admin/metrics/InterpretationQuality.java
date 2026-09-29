package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.List;

/** "AI가 실제로 쓸 만한가"에 답하는 한 묶음. */
public record InterpretationQuality(
        MetricWindow window,
        List<SourceOutcome> bySource,
        List<Bucket> confidenceHistogram,
        List<LabelCount> reviewReasons,
        LatencyPercentiles latency,
        double retryRate,
        double truncatedRate,
        List<ModelOutcome> byModel,
        List<ProposalKindOutcome> byKind) {}
