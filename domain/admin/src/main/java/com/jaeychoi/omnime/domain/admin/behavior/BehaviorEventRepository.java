package com.jaeychoi.omnime.domain.admin.behavior;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 사용 행동 화면들이 함께 쓰는 앱 이벤트 집계. 기간은 {@code >= from AND < to}이고 사람은 {@code user_id}로 센다. */
public interface BehaviorEventRepository {

    /**
     * 앱 이벤트가 쌓이기 시작한 때 — 표에서 가장 먼저 <b>받은</b> 이벤트의 시각. 기기 시각이 아니라 받은 시각인 이유는 시계가 틀린 기기
     * 하나가 이 날짜를 몇 년 앞으로 끌고 갈 수 있어서다. 필터와 무관하다. 표가 비어 있으면 없다.
     */
    Optional<Instant> measuredSince();

    /** 기간 안에 앱 이벤트를 하나라도 보낸 사람 수. 사용 행동 화면의 비율이 전부 이것을 분모로 쓴다. */
    long activeUsers(MetricWindow window, EventFilter filter);

    /**
     * 단계마다 <b>앞 단계를 모두 거친 사람</b> 가운데 이 단계 이벤트를 보낸 사람을 센다. 순서는 묻지 않는다 — 온보딩 시작과 첫 장면이 같은
     * 순간에 실려 어느 쪽이 먼저 찍힐지 정해져 있지 않다. 단계는 준 순서 그대로, 한 건도 없는 단계도 0으로 돌려준다. {@code events}는 그
     * 사람들이 보낸 이 단계 이벤트 수다.
     */
    List<FunnelStep> countCumulative(List<BehaviorStep> steps, MetricWindow window, EventFilter filter);

    /** {@code conversation_closed} 가운데 {@code sent=false}인 것을 들어온 곳({@code entry})별로. 많은 순. */
    List<AbandonedEntry> abandonedEntries(MetricWindow window, EventFilter filter);
}
