package com.jaeychoi.omnime.domain.admin.usage;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 사용량·리텐션·탭·가져오기 집계. 활성은 {@code user_daily_activity}(앱 버전 무관), 행동은
 * {@code analytics_events}(계측된 빌드만), 가져오기 결과는 {@code interpretation_jobs}(서버 이력)에서 읽는다.
 */
public interface UsageMetricsRepository {

    /** {@code firstDay}부터 {@code lastDay}까지(둘 다 포함) UTC 날짜마다 DAU·WAU·MAU·참여 사용자. */
    List<ActiveUsersDay> activeUsersByDay(LocalDate firstDay, LocalDate lastDay, boolean excludeTestUsers);

    /** 날짜 범위의 활성 사용자와, 그중 참여 이벤트를 보낸 사용자. */
    ActiveVersusEngaged activeVersusEngaged(LocalDate firstDay, LocalDate lastDay, boolean excludeTestUsers);

    /**
     * {@code [signupFrom, signupTo)}에 가입한 사용자를 UTC 주(월요일 시작)로 묶는다. {@code today} 이전에
     * 끝난 날만 리텐션 대상(eligible)이다.
     */
    List<RetentionCohort> retentionCohorts(
            Instant signupFrom, Instant signupTo, LocalDate today, boolean excludeTestUsers);

    List<TabStat> tabViews(MetricWindow window, EventFilter filter);

    /** {@code app_foregrounded} 바로 다음(같은 사용자·세션)에 온 {@code tab_viewed}의 탭. */
    List<FunnelValueCount> firstTabsAfterForeground(MetricWindow window, EventFilter filter);

    List<ImportSourceOutcome> importOutcomes(MetricWindow window, boolean excludeTestUsers);

    List<SubmitFailure> submitFailures(MetricWindow window, EventFilter filter);
}
