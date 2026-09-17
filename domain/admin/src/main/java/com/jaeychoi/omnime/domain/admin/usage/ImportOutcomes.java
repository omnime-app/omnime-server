package com.jaeychoi.omnime.domain.admin.usage;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 가져오기가 어떻게 끝나는지. <b>출처가 둘이다</b> — {@code bySource}는 서버가 받은 해석 잡
 * ({@code interpretation_jobs}, 모든 빌드)이고 {@code submitted}·{@code failed}·{@code failures}는 앱
 * 이벤트(계측된 빌드)다. 앱 버전 필터는 이벤트 쪽에만 걸린다.
 *
 * <p>{@code submitFailureRate}는 제출 시도(성공 + 실패 이벤트) 중 실패 이벤트의 비율이다.
 */
public record ImportOutcomes(
        MetricWindow window,
        EventFilter filter,
        List<ImportSourceOutcome> bySource,
        FunnelStep submitted,
        FunnelStep failed,
        double submitFailureRate,
        List<SubmitFailure> failures) {}
