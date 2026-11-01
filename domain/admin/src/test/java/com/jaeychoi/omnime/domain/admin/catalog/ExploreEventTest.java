package com.jaeychoi.omnime.domain.admin.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.feature.FeatureDay;
import com.jaeychoi.omnime.domain.admin.feature.FeatureTrendRepository;
import com.jaeychoi.omnime.domain.admin.feature.PropValueCount;
import com.jaeychoi.omnime.domain.admin.feature.ServerFeature;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

class ExploreEventTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-10-01T00:00:00Z"), Instant.parse("2026-10-04T00:00:00Z"));

    private static final EventCatalog CATALOG = EventCatalog.parse(new ByteArrayInputStream(
            """
            groups:
              - {key: ai, name: AI}
            events:
              - name: ai_opened
                group: ai
                properties:
                  - {name: entry, type: string}
                  - {name: sent, type: bool}
                  - {name: text_length, type: int}
            """
                    .getBytes(StandardCharsets.UTF_8)));

    private final List<String> splitKeys = new ArrayList<>();

    @Test
    @DisplayName("사람·건수와 기간의 모든 날을 주고, 빈 날은 0이다")
    void countsAndFillsEveryDay() {
        EventExploration explored = explore().of("ai_opened", null, WINDOW, EventFilter.none());

        assertThat(explored.users()).isEqualTo(4);
        assertThat(explored.count()).isEqualTo(9);
        assertThat(explored.daily())
                .extracting(FeatureDay::day, FeatureDay::count)
                .containsExactly(
                        tuple(LocalDate.parse("2026-10-01"), 0L),
                        tuple(LocalDate.parse("2026-10-02"), 9L),
                        tuple(LocalDate.parse("2026-10-03"), 0L));
        assertThat(explored.breakdown()).isNull();
        assertThat(splitKeys).isEmpty();
    }

    @Test
    @DisplayName("카탈로그에 적힌 string·bool 속성으로 나눈다")
    void splitsByCatalogProperty() {
        EventExploration explored = explore().of("ai_opened", "entry", WINDOW, EventFilter.none());

        assertThat(explored.breakdown().prop()).isEqualTo("entry");
        assertThat(explored.breakdown().values())
                .extracting(PropValueCount::value)
                .containsExactly("tab");
        assertThat(splitKeys).containsExactly("entry");
    }

    @Test
    @DisplayName("카탈로그에 없는 속성·int 속성으로는 나누지 않는다 — 아무 키나 GROUP BY 하지 않는다")
    void refusesPropertiesOutsideTheCatalog() {
        ExploreEvent explore = explore();

        assertThatThrownBy(() -> explore.of("ai_opened", "email", WINDOW, EventFilter.none()))
                .isInstanceOf(InvalidBreakdownException.class);
        assertThatThrownBy(() -> explore.of("ai_opened", "text_length", WINDOW, EventFilter.none()))
                .isInstanceOf(InvalidBreakdownException.class);
        assertThat(splitKeys).isEmpty();
    }

    @Test
    @DisplayName("카탈로그에 없는 이벤트는 열지 않는다")
    void refusesEventsOutsideTheCatalog() {
        assertThatThrownBy(() -> explore().of("memo_sent", null, WINDOW, EventFilter.none()))
                .isInstanceOf(CatalogEventNotFoundException.class);
    }

    @Test
    @DisplayName("분류 안 된 이벤트는 카탈로그 이름 밖에서 센다")
    void unclassifiedAsksOutsideTheCatalog() {
        List<Set<String>> asked = new ArrayList<>();
        UnclassifiedEvents unclassified = new GetUnclassifiedEvents(CATALOG, (known, window, filter) -> {
                    asked.add(known);
                    return List.of(new UnclassifiedEvent("memo_sent", 3));
                })
                .of(WINDOW, EventFilter.none());

        assertThat(asked).containsExactly(Set.of("ai_opened"));
        assertThat(unclassified.events()).containsExactly(new UnclassifiedEvent("memo_sent", 3));
    }

    private ExploreEvent explore() {
        FunnelRepository events = new FunnelRepository() {
            @Override
            public List<FunnelStep> countSteps(
                    List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                return List.of(new FunnelStep(steps.getFirst().name(), 4, 9));
            }

            @Override
            public List<FunnelValueCount> breakDownBy(
                    String name, String propKey, MetricWindow window, EventFilter filter) {
                splitKeys.add(propKey);
                return List.of(new FunnelValueCount("tab", 4, 9));
            }
        };
        FeatureTrendRepository trend = new FeatureTrendRepository() {
            @Override
            public List<FeatureDay> eventByDay(String event, MetricWindow window, EventFilter filter) {
                return List.of(new FeatureDay(LocalDate.parse("2026-10-02"), 4, 9));
            }

            @Override
            public List<FeatureDay> serverByDay(ServerFeature feature, MetricWindow window, boolean excludeTestUsers) {
                return List.of();
            }
        };
        return new ExploreEvent(CATALOG, events, trend);
    }
}
