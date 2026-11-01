package com.jaeychoi.omnime.domain.admin.catalog;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.admin.feature.FeatureDay;
import com.jaeychoi.omnime.domain.admin.feature.FeatureTrendRepository;
import com.jaeychoi.omnime.domain.admin.feature.PropBreakdown;
import com.jaeychoi.omnime.domain.admin.feature.PropValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 이벤트 탐색 — 카탈로그의 이벤트 하나를 사람·건수·하루별로, 원하면 속성 하나로 나눠 본다. 새 이벤트는 카탈로그 한 줄이면 여기 나온다.
 *
 * <p><b>나누는 속성은 카탈로그에 적힌 것만</b>이다({@link CatalogProperty#breakable()}). 아무 키나 받아 GROUP BY 하면 콘솔이 원장의 어떤
 * 값이든 꺼내 볼 수 있게 되고, 개수·길이 같은 값은 수백 칸으로 쪼개진다. 기간은 {@link MetricWindow}가 최대 92일로 막는다.
 *
 * <p>세는 길은 기능 선택({@code GetBehaviorFeature})과 같은 포트다 — 같은 이벤트를 두 화면이 다르게 세면 숫자가 어긋난다.
 */
@RequiredArgsConstructor
public class ExploreEvent {

    private final EventCatalog catalog;
    private final FunnelRepository events;
    private final FeatureTrendRepository trend;

    /** @param breakdown 나눠 볼 속성 이름. 없으면 null */
    public EventExploration of(String name, String breakdown, MetricWindow window, EventFilter filter) {
        CatalogEvent event = catalog.find(name).orElseThrow(() -> new CatalogEventNotFoundException(name));
        String prop = breakdown == null || breakdown.isBlank() ? null : breakdown.trim();
        if (prop != null) {
            CatalogProperty property = event.property(prop)
                    .orElseThrow(() ->
                            new InvalidBreakdownException("property " + prop + " is not in the catalog for " + name));
            if (!property.breakable()) {
                throw new InvalidBreakdownException("property " + name + "." + prop + " is an int and cannot be split");
            }
        }
        FunnelStep step = events.countSteps(
                        List.of(FunnelStepDefinition.single(name)), window, FunnelMode.INDEPENDENT, filter)
                .getFirst();
        PropBreakdown split = prop == null
                ? null
                : new PropBreakdown(
                        prop,
                        events.breakDownBy(name, prop, window, filter).stream()
                                .map(value -> new PropValueCount(value.value(), value.users(), value.events()))
                                .toList());
        return new EventExploration(
                name, step.users(), step.events(), filled(window, trend.eventByDay(name, window, filter)), split);
    }

    private static List<FeatureDay> filled(MetricWindow window, List<FeatureDay> counted) {
        Map<LocalDate, FeatureDay> byDay =
                counted.stream().collect(Collectors.toMap(FeatureDay::day, Function.identity(), (left, right) -> left));
        return window.utcDays().stream()
                .map(day -> byDay.getOrDefault(day, new FeatureDay(day, 0, 0)))
                .toList();
    }
}
