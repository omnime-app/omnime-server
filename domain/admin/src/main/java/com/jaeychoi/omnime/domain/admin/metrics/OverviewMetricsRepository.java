package com.jaeychoi.omnime.domain.admin.metrics;

import java.time.Instant;
import java.util.List;

public interface OverviewMetricsRepository {

    long countSignups(MetricWindow window);

    long countSchedulesCreated(MetricWindow window);

    /** 다섯 상태(PENDING/RUNNING/DONE/NO_SCHEDULE/FAILED) 중 값이 있는 것만 돌아온다. */
    List<LabelCount> countJobsByStatus(MetricWindow window);

    /** 아직 시작하지 못한 잡. 큐가 죽었거나 워커가 없다는 뜻이다. */
    long countPendingOlderThan(Instant threshold);

    /** 시작했는데 끝나지 않은 잡. 워커가 물고 죽었다는 뜻이다. */
    long countRunningStartedBefore(Instant threshold);

    /** 기간과 무관하다. 밀린 것은 지금 밀린 것이다. */
    long countOpenInquiries();

    /** 시간 단위 접수량. label은 ISO-8601 시각(UTC 정시)이다. */
    List<LabelCount> countJobsByHour(MetricWindow window);
}
