package com.jaeychoi.omnime.domain.admin.feature;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

class GetFeatureUsageTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-09-10T00:00:00Z"), Instant.parse("2026-09-17T00:00:00Z"));

    /** 앱에서 없어진 이벤트(2026-09-29 계약)는 정의에 남기지 않는다. */
    private static final List<String> REMOVED = List.of(
            "add_button_expanded",
            "add_action_selected",
            "inbox_viewed",
            "request_history_opened",
            "step_suggestion_requested",
            "step_suggestion_declined",
            "proposal_detail_opened",
            "onboarding_skipped",
            "import_input_dismissed");

    @Test
    @DisplayName("묶음은 정해진 순서이고, 이벤트 항목과 서버 항목을 한 줄에 섞는다")
    void groupsComeInOrderAndMixEventAndServerItems() {
        FeatureUsage usage = new GetFeatureUsage(
                        events(),
                        (feature, window, excludeTestUsers) ->
                                new FeatureItem(feature.label(), FeatureItem.SERVER, 7, 3))
                .of(WINDOW, EventFilter.none());

        assertThat(usage.groups())
                .extracting(FeatureGroup::group)
                .containsExactly(
                        "memo",
                        "share",
                        "calendar_sync",
                        "course",
                        "challenge",
                        "recurring_drag",
                        "search",
                        "widget",
                        "tabs");
        assertThat(usage.groups().getFirst().items())
                .containsExactly(
                        new FeatureItem("memo_saved", FeatureItem.EVENT, 4, 2),
                        new FeatureItem("memo_sent", FeatureItem.EVENT, 4, 2),
                        new FeatureItem("memo_requests", FeatureItem.SERVER, 7, 3));
        assertThat(usage.groups().stream()
                        .flatMap(group -> group.items().stream())
                        .map(FeatureItem::label))
                .doesNotContainAnyElementsOf(REMOVED);
    }

    private static FunnelRepository events() {
        return new FunnelRepository() {
            @Override
            public List<FunnelStep> countSteps(
                    List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                return steps.stream()
                        .map(step -> new FunnelStep(step.name(), 2, 4))
                        .toList();
            }

            @Override
            public List<FunnelValueCount> breakDownBy(
                    String name, String propKey, MetricWindow window, EventFilter filter) {
                return List.of();
            }
        };
    }
}
