package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.List;

public interface ScreeningMetricsRepository {

    List<LabelCount> countsByStatus(MetricWindow window);

    /** 점수는 일정 앵커 유사도에서 잡담 앵커 유사도를 뺀 값이라 음수가 나온다. 칸은 0.05 간격이다. */
    List<ScoreBucket> scoreHistogram(MetricWindow window);

    /** 선별을 통과한 메시지에서 시작된 잡 중 {@code NO_SCHEDULE}로 끝난 비율. */
    double wastedRate(MetricWindow window);

    List<LabelCount> countsByEmbeddingModel(MetricWindow window);
}
