package com.jaeychoi.omnime.domain.admin.feature;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelBreakdown;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

class GetFeatureActionsTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-09-10T00:00:00Z"), Instant.parse("2026-09-17T00:00:00Z"));

    private final List<FunnelMode> modes = new ArrayList<>();
    private final List<String> brokenDown = new ArrayList<>();

    @Test
    @DisplayName("기능 묶음은 정해진 순서로 오고, 묶음 안의 행동도 정해진 순서다")
    void returnsGroupsAndActionsInScreenOrder() {
        FeatureActions actions = getFeatureActions(0).of(WINDOW, EventFilter.none());

        assertThat(actions.groups())
                .extracting(FeatureActionGroup::group)
                .containsExactly(
                        "schedule_type", "steps", "proposals", "upcoming", "location", "entry", "settings", "update");
        assertThat(actions.groups().get(0).actions())
                .extracting(FeatureAction::name)
                .containsExactly(
                        "event_check_toggled",
                        "category_created",
                        "category_type_changed",
                        "category_type_change_cancelled",
                        "category_type_guide_opened",
                        "category_type_guide_chosen",
                        "challenge_stopped");
        assertThat(actions.groups().get(2).actions())
                .extracting(FeatureAction::name)
                .containsExactly(
                        "proposal_accepted",
                        "proposal_rejected",
                        "proposal_detail_opened",
                        "proposal_resolved_elsewhere",
                        "import_retried");
    }

    @Test
    @DisplayName("탭별 행동과 같은 독립 모드로 세고, 한 건도 없는 행동은 쪼개러 가지 않는다")
    void countsIndependentlyAndSkipsBreakdownsOfEmptyActions() {
        FeatureActions actions = getFeatureActions(0).of(WINDOW, EventFilter.none());

        assertThat(modes).containsExactly(FunnelMode.INDEPENDENT);
        assertThat(brokenDown).isEmpty();
        assertThat(action(actions, "proposal_accepted").breakdowns())
                .extracting(FunnelBreakdown::key)
                .containsExactly("kind", "surface", "category_source", "bulk");
        assertThat(action(actions, "step_suggestion_declined").breakdowns()).isEmpty();
    }

    @Test
    @DisplayName("속성 값은 저장된 그대로 쪼갠다 — 옛 값 addSteps와 새 값 add_steps를 합치지 않는다")
    void keepsStoredValuesAsTheyAre() {
        FeatureActions actions = getFeatureActions(3).of(WINDOW, EventFilter.none());

        assertThat(brokenDown).contains("proposal_accepted.kind", "search_opened.layout", "update_store_opened.from");
        assertThat(action(actions, "proposal_accepted").breakdowns().get(0).values())
                .extracting(FunnelValueCount::value)
                .containsExactly("addSteps", "add_steps");
    }

    private GetFeatureActions getFeatureActions(long eventsPerAction) {
        return new GetFeatureActions(new FunnelRepository() {
            @Override
            public List<FunnelStep> countSteps(
                    List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                modes.add(mode);
                return steps.stream()
                        .map(step -> new FunnelStep(step.name(), eventsPerAction, eventsPerAction))
                        .toList();
            }

            @Override
            public List<FunnelValueCount> breakDownBy(
                    String name, String propKey, MetricWindow window, EventFilter filter) {
                brokenDown.add(name + "." + propKey);
                return List.of(new FunnelValueCount("addSteps", 1, 1), new FunnelValueCount("add_steps", 1, 2));
            }
        });
    }

    private static FeatureAction action(FeatureActions actions, String name) {
        return actions.groups().stream()
                .flatMap(group -> group.actions().stream())
                .filter(action -> action.name().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
