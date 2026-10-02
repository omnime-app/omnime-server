package com.jaeychoi.omnime.domain.admin.feature;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 기능 선택의 항목 하나를 펼친다 — 합계, UTC 하루별 계열(빈 날은 0), 서버가 정한 속성별 나눔({@link BehaviorFeature#breakdownProps()}).
 * 합계와 나눔은 목록과 같은 포트로 세어 목록의 숫자와 어긋나지 않는다. 목록에 없는 {@code key}는
 * {@link BehaviorFeatureNotFoundException}이다.
 */
@RequiredArgsConstructor
public class GetBehaviorFeature {

    private final FunnelRepository events;
    private final FeatureUsageRepository server;
    private final FeatureTrendRepository trend;

    public BehaviorFeatureDetail of(String key, MetricWindow window, EventFilter filter) {
        BehaviorFeature feature =
                BehaviorFeature.find(key).orElseThrow(() -> new BehaviorFeatureNotFoundException(key));
        if (feature.server().isPresent()) {
            ServerFeature serverFeature = feature.server().get();
            FeatureItem counted = server.count(serverFeature, window, filter.excludeTestUsers());
            return new BehaviorFeatureDetail(
                    key,
                    counted.users(),
                    counted.count(),
                    filled(window, trend.serverByDay(serverFeature, window, filter.excludeTestUsers())),
                    List.of());
        }
        FunnelStep step = events.countSteps(
                        List.of(FunnelStepDefinition.single(key)), window, FunnelMode.INDEPENDENT, filter)
                .getFirst();
        List<PropBreakdown> breakdowns = feature.breakdownProps().stream()
                .map(prop -> new PropBreakdown(
                        prop,
                        events.breakDownBy(key, prop, window, filter).stream()
                                .map(value -> new PropValueCount(value.value(), value.users(), value.events()))
                                .toList()))
                .toList();
        return new BehaviorFeatureDetail(
                key, step.users(), step.events(), filled(window, trend.eventByDay(key, window, filter)), breakdowns);
    }

    private static List<FeatureDay> filled(MetricWindow window, List<FeatureDay> counted) {
        Map<LocalDate, FeatureDay> byDay =
                counted.stream().collect(Collectors.toMap(FeatureDay::day, Function.identity(), (left, right) -> left));
        return window.utcDays().stream()
                .map(day -> byDay.getOrDefault(day, new FeatureDay(day, 0, 0)))
                .toList();
    }
}
