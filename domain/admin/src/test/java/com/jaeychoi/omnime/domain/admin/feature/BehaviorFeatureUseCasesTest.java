package com.jaeychoi.omnime.domain.admin.feature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.behavior.AbandonedEntry;
import com.jaeychoi.omnime.domain.admin.behavior.BehaviorEventRepository;
import com.jaeychoi.omnime.domain.admin.behavior.BehaviorStep;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

class BehaviorFeatureUseCasesTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-10-01T00:00:00Z"), Instant.parse("2026-10-03T00:00:00Z"));

    @Test
    @DisplayName("기능 선택은 기능 사용의 항목을 전부 잇고, 카탈로그의 나머지 이벤트와 함께 사람 수가 많은 순이다")
    void listsEveryFeatureUsageItemPlusAddedOnesByUsers() {
        BehaviorFeatures features = new GetBehaviorFeatures(
                        events(),
                        (feature, window, excludeTestUsers) ->
                                new FeatureItem(feature.label(), FeatureItem.SERVER, 7, 3),
                        behavior(10))
                .of(WINDOW, EventFilter.none());

        assertThat(features.items())
                .extracting(BehaviorFeatureItem::key)
                .containsAll(GetFeatureUsage.items().stream()
                        .map(item -> item.feature() == null
                                ? item.event()
                                : item.feature().label())
                        .toList())
                .contains(
                        "conversation_opened",
                        "omni_message_sent",
                        "event_form_opened",
                        "manual_event_created",
                        "proposal_accepted",
                        "proposal_rejected",
                        "screen_viewed",
                        "shift_plan_saved",
                        "roster_created",
                        "omni_card_answered",
                        "voice_capture_started",
                        "category_created")
                .doesNotHaveDuplicates();
        assertThat(features.items().getFirst())
                .extracting(
                        BehaviorFeatureItem::key,
                        BehaviorFeatureItem::source,
                        BehaviorFeatureItem::users,
                        BehaviorFeatureItem::userShare)
                .containsExactly("conversation_opened", FeatureItem.EVENT, 5L, 0.5);
        assertThat(features.items()).isSortedAccordingTo((left, right) -> Long.compare(right.users(), left.users()));
        assertThat(features.activeUsers()).isEqualTo(10);
    }

    @Test
    @DisplayName("이벤트 항목을 펼치면 카탈로그의 나눌 수 있는 속성으로 나누고 빈 날은 0으로 채운다")
    void eventDetailBreaksDownByServerChosenProps() {
        BehaviorFeatureDetail detail = new GetBehaviorFeature(
                        events(),
                        (feature, window, excludeTestUsers) ->
                                new FeatureItem(feature.label(), FeatureItem.SERVER, 0, 0),
                        trend())
                .of("conversation_opened", WINDOW, EventFilter.none());

        assertThat(detail.users()).isEqualTo(5);
        assertThat(detail.daily())
                .extracting(FeatureDay::day, FeatureDay::count)
                .containsExactly(tuple(LocalDate.parse("2026-10-01"), 0L), tuple(LocalDate.parse("2026-10-02"), 4L));
        assertThat(detail.breakdowns()).extracting(PropBreakdown::prop).containsExactly("entry", "pending_bucket");
        assertThat(detail.breakdowns().getFirst().values()).containsExactly(new PropValueCount("tab", 2, 3));
    }

    @Test
    @DisplayName("서버 기록 항목은 나눌 속성이 없고, 목록에 없는 항목은 찾지 못한다")
    void serverDetailHasNoBreakdownsAndUnknownKeyIsNotFound() {
        GetBehaviorFeature useCase = new GetBehaviorFeature(
                events(),
                (feature, window, excludeTestUsers) -> new FeatureItem(feature.label(), FeatureItem.SERVER, 7, 3),
                trend());

        BehaviorFeatureDetail detail = useCase.of("share_joins", WINDOW, EventFilter.none());

        assertThat(detail.count()).isEqualTo(7);
        assertThat(detail.breakdowns()).isEmpty();
        assertThat(detail.daily()).extracting(FeatureDay::count).containsExactly(0L, 1L);
        assertThatThrownBy(() -> useCase.of("no_such_feature", WINDOW, EventFilter.none()))
                .isInstanceOf(BehaviorFeatureNotFoundException.class);
    }

    /** {@code conversation_opened}만 5명, 나머지 이벤트는 1명이다. */
    private static FunnelRepository events() {
        return new FunnelRepository() {
            @Override
            public List<FunnelStep> countSteps(
                    List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                return steps.stream()
                        .map(step -> step.name().equals("conversation_opened")
                                ? new FunnelStep(step.name(), 5, 9)
                                : new FunnelStep(step.name(), 1, 1))
                        .toList();
            }

            @Override
            public List<FunnelValueCount> breakDownBy(
                    String name, String propKey, MetricWindow window, EventFilter filter) {
                return List.of(new FunnelValueCount("tab", 2, 3));
            }
        };
    }

    private static FeatureTrendRepository trend() {
        return new FeatureTrendRepository() {
            @Override
            public List<FeatureDay> eventByDay(String event, MetricWindow window, EventFilter filter) {
                return List.of(new FeatureDay(LocalDate.parse("2026-10-02"), 2, 4));
            }

            @Override
            public List<FeatureDay> serverByDay(ServerFeature feature, MetricWindow window, boolean excludeTestUsers) {
                return List.of(new FeatureDay(LocalDate.parse("2026-10-02"), 1, 1));
            }
        };
    }

    private static BehaviorEventRepository behavior(long activeUsers) {
        return new BehaviorEventRepository() {
            @Override
            public Optional<Instant> measuredSince() {
                return Optional.empty();
            }

            @Override
            public long activeUsers(MetricWindow window, EventFilter filter) {
                return activeUsers;
            }

            @Override
            public List<FunnelStep> countCumulative(List<BehaviorStep> steps, MetricWindow window, EventFilter filter) {
                return List.of();
            }

            @Override
            public List<AbandonedEntry> abandonedEntries(MetricWindow window, EventFilter filter) {
                return List.of();
            }
        };
    }
}
