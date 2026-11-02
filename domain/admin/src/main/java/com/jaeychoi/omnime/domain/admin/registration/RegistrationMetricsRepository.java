package com.jaeychoi.omnime.domain.admin.registration;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 일정 등록 집계. 방문은 앱 이벤트({@code analytics_events.conversation_opened}), 나머지는 서버 기록({@code interpretation_jobs}·
 * {@code interpretations}·{@code schedules})이다. 각 숫자의 뜻은 응답 record에 적었다.
 */
public interface RegistrationMetricsRepository {

    /** "AI로 등록" 다섯 단계를 {@link AiRegistrations} 순서대로. 한 건도 없는 단계도 0으로 자리를 지킨다. */
    List<FunnelStep> aiFunnel(
            MetricWindow window, RegistrationCounting counting, Optional<String> entry, EventFilter filter);

    /** 들어온 곳별 방문과 요청. 방문이 많은 곳부터. {@code conversation_opened}에 {@code entry}가 없으면 {@code (unknown)}이다. */
    List<EntryConversion> entries(MetricWindow window, RegistrationCounting counting, EventFilter filter);

    /** 보낸 방식별 요청 결과와 등록. 요청이 많은 방식부터. */
    List<RequestSourceOutcome> sources(MetricWindow window, boolean excludeTestUsers);

    /** 기간 안에 사용자가 보낸 요청이 남긴 제안의 등록 결과. 메신저 요청은 빠진다. */
    RegistrationOutcomes outcomes(MetricWindow window, boolean excludeTestUsers);

    /** 기간 안에 손으로 만든 일정(출처 줄 {@code schedule_origins}가 없는 일정, 지운 것 포함)의 사람 수와 일정 수. */
    FunnelStep manualSchedules(String stepName, MetricWindow window, boolean excludeTestUsers);
}
