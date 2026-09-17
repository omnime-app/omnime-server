package com.jaeychoi.omnime.domain.admin.usage;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetImportOutcomes {

    private final UsageMetricsRepository metrics;
    private final FunnelRepository events;

    public ImportOutcomes of(MetricWindow window, EventFilter filter) {
        List<FunnelStep> attempts = events.countSteps(
                List.of(
                        FunnelStepDefinition.single("import_submitted"),
                        FunnelStepDefinition.single("import_submit_failed")),
                window,
                FunnelMode.INDEPENDENT,
                filter);
        FunnelStep submitted = attempts.get(0);
        FunnelStep failed = attempts.get(1);
        long tries = submitted.events() + failed.events();
        return new ImportOutcomes(
                window,
                filter,
                metrics.importOutcomes(window, filter.excludeTestUsers()),
                submitted,
                failed,
                tries == 0 ? 0d : (double) failed.events() / tries,
                metrics.submitFailures(window, filter));
    }
}
