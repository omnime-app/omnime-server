package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.List;

/**
 * "잡담을 잘 거르나"에 답하는 한 묶음.
 *
 * <p>{@code wastedRate}가 이 화면의 값이다. 선별을 통과했는데 일정이 없었던 잡은 AI 호출 비용이
 * 그대로 버려진 자리이고, 임계값을 어느 쪽으로 옮길지를 이 숫자가 정한다.
 */
public record ScreeningMetrics(
        MetricWindow window,
        List<LabelCount> countsByStatus,
        List<ScoreBucket> scoreHistogram,
        double wastedRate,
        List<LabelCount> byEmbeddingModel) {}
