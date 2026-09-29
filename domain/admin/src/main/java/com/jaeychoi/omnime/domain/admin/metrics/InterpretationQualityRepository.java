package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.List;

public interface InterpretationQualityRepository {

    List<SourceOutcome> outcomesBySource(MetricWindow window);

    /** 0.0부터 0.1 간격 열 칸. 자동 확정 임계선을 이 위에 겹쳐 그린다. */
    List<Bucket> confidenceHistogram(MetricWindow window);

    /** {@code review_reason}이 NULL인 행은 세지 않는다 — 물을 이유가 없었다는 뜻이라 사유가 아니다. */
    List<LabelCount> reviewReasons(MetricWindow window);

    LatencyPercentiles latency(MetricWindow window);

    /** 재시도로 만들어진 잡의 비율. */
    double retryRate(MetricWindow window);

    /** 상한에 걸려 잘린 제안의 비율. */
    double truncatedRate(MetricWindow window);

    List<ModelOutcome> outcomesByModel(MetricWindow window);

    /** 기간 안에 만들어진 제안을 조치({@code interpretations.type})별로. 제안이 많은 조치부터. */
    List<ProposalKindOutcome> outcomesByKind(MetricWindow window);
}
