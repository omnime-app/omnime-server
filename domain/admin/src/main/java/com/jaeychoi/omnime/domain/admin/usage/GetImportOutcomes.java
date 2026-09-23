package com.jaeychoi.omnime.domain.admin.usage;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 가져오기 결과와 제출 실패율.
 *
 * <p><b>실패율은 {@code import_submit_failed / import_submitted}다.</b> 앱은 제출을 보내기 전에
 * {@code import_submitted}를 남기므로, 실패한 제출은 제출 이벤트와 실패 이벤트를 하나씩 갖는다. 예전처럼
 * 분모를 제출 + 실패로 잡으면 실패한 시도가 분모에 두 번 들어가 실패율이 낮게 나온다.
 *
 * <p>다시 보내기({@code source=retry})는 제출 이벤트 없이 실패만 남긴다. 분자에 넣으면 짝 없는 실패가
 * 비율을 부풀리므로 따로 센다.
 */
@RequiredArgsConstructor
public class GetImportOutcomes {

    static final String SUBMITTED = "import_submitted";
    static final String FAILED = "import_submit_failed";
    static final String RETRY_SOURCE = "retry";

    private final UsageMetricsRepository metrics;
    private final FunnelRepository events;

    public ImportOutcomes of(MetricWindow window, EventFilter filter) {
        List<FunnelStep> attempts = events.countSteps(
                List.of(FunnelStepDefinition.single(SUBMITTED), FunnelStepDefinition.single(FAILED)),
                window,
                FunnelMode.INDEPENDENT,
                filter);
        FunnelStep submitted = attempts.get(0);
        FunnelStep failed = attempts.get(1);
        List<FunnelValueCount> submittedBySource =
                submitted.events() == 0 ? List.of() : events.breakDownBy(SUBMITTED, "source", window, filter);
        List<FunnelValueCount> failedBySource =
                failed.events() == 0 ? List.of() : events.breakDownBy(FAILED, "source", window, filter);
        FunnelValueCount retryFailed = failedBySource.stream()
                .filter(value -> RETRY_SOURCE.equals(value.value()))
                .findFirst()
                .orElse(new FunnelValueCount(RETRY_SOURCE, 0, 0));
        long firstTryFailures = failed.events() - retryFailed.events();
        return new ImportOutcomes(
                window,
                filter,
                metrics.importOutcomes(window, filter.excludeTestUsers()),
                submitted,
                failed,
                submitted.events() == 0 ? 0d : (double) firstTryFailures / submitted.events(),
                metrics.submitFailures(window, filter),
                bySource(submittedBySource, failedBySource),
                retryFailed);
    }

    /** 제출이 많은 출처부터, 제출 없이 실패만 있는 출처는 그 뒤에. 다시 보내기는 짝이 없어 뺀다. */
    private static List<SourceFailureRate> bySource(
            List<FunnelValueCount> submittedBySource, List<FunnelValueCount> failedBySource) {
        Map<String, long[]> counts = new LinkedHashMap<>();
        submittedBySource.stream()
                .filter(value -> !RETRY_SOURCE.equals(value.value()))
                .forEach(value -> counts.computeIfAbsent(value.value(), ignored -> new long[2])[0] = value.events());
        failedBySource.stream()
                .filter(value -> !RETRY_SOURCE.equals(value.value()))
                .forEach(value -> counts.computeIfAbsent(value.value(), ignored -> new long[2])[1] = value.events());
        return counts.entrySet().stream()
                .map(entry -> SourceFailureRate.of(entry.getKey(), entry.getValue()[0], entry.getValue()[1]))
                .toList();
    }
}
