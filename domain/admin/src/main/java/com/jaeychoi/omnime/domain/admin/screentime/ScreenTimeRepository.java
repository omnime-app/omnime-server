package com.jaeychoi.omnime.domain.admin.screentime;

import java.time.Duration;
import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 화면 머문 시간의 앱 이벤트 집계. 뜻은 {@link ScreenTimeSummary}·{@link TabTime}에 있다. */
public interface ScreenTimeRepository {

    ScreenTimeSummary summary(MetricWindow window, EventFilter filter);

    /**
     * 자리마다 머문 시간. 이벤트가 있는 자리만 돌려주고 {@code share}는 0이다. AI 체류는 연 뒤 {@code aiVisitLimit} 안에 닫은 것만
     * 센다 — 닫기를 잃은 방문이 몇 시간짜리 체류로 남지 않게 한다. 기간 끝 직전에 연 방문은 끝 뒤의 닫기까지 본다.
     */
    List<TabTime> tabs(MetricWindow window, EventFilter filter, Duration aiVisitLimit);

    /** 한 번 사용 길이를 이 경계들(오름차순, 첫 값 0)로 나눈 칸. 빈 칸은 빠질 수 있다. */
    List<SessionLengthBucket> sessionLengths(MetricWindow window, EventFilter filter, List<Integer> lowerBounds);

    /** UTC 하루·자리별 머문 초. 값이 있는 날만. AI 체류는 {@link #tabs}와 같은 규칙이다. */
    List<TabDay> daily(MetricWindow window, EventFilter filter, Duration aiVisitLimit);

    /** 탭 이동을 {@code (from, to)}별로. {@code share}는 0이다. */
    List<TabTransition> transitions(MetricWindow window, EventFilter filter);
}
