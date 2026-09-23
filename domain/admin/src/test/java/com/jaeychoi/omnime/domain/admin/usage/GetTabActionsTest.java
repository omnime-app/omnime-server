package com.jaeychoi.omnime.domain.admin.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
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

class GetTabActionsTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-09-10T00:00:00Z"), Instant.parse("2026-09-17T00:00:00Z"));

    private final GetTabActions getTabActions = new GetTabActions(new FunnelRepository() {
        @Override
        public List<FunnelStep> countSteps(
                List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
            return steps.stream().map(step -> new FunnelStep(step.name(), 0, 0)).toList();
        }

        @Override
        public List<FunnelValueCount> breakDownBy(
                String name, String propKey, MetricWindow window, EventFilter filter) {
            return List.of();
        }
    });

    @Test
    @DisplayName("행동은 앱에서 그 화면이 붙은 탭으로 묶는다 — 일정 상세와 머리줄 검색은 공통이다")
    void groupsActionsByTheTabTheirScreenBelongsTo() {
        TabActions actions = getTabActions.of(WINDOW, EventFilter.none());

        assertThat(actions.actions())
                .extracting(TabAction::tab, TabAction::name)
                .containsExactly(
                        tuple("common", "event_opened"),
                        tuple("common", "event_edited"),
                        tuple("common", "event_deleted"),
                        tuple("common", "undo_used"),
                        tuple("common", "source_evidence_opened"),
                        tuple("common", "notification_opened"),
                        tuple("common", "search_used"),
                        tuple("calendar", "calendar_mode_changed"),
                        tuple("calendar", "calendar_day_selected"),
                        tuple("calendar", "event_moved"),
                        tuple("inbox", "inbox_viewed"),
                        tuple("inbox", "request_history_opened"),
                        tuple("settings", "settings_item_opened"));
    }

    @Test
    @DisplayName("검색은 어느 탭에서 열었는지와 결과 개수 구간으로 쪼갠다")
    void splitsSearchByTheTabItWasOpenedFrom() {
        TabActions actions = getTabActions.of(WINDOW, EventFilter.none());

        assertThat(actions.actions())
                .filteredOn(action -> action.name().equals("search_used"))
                .singleElement()
                .extracting(action ->
                        action.breakdowns().stream().map(FunnelBreakdown::key).toList())
                .isEqualTo(List.of("from_tab", "result_count_bucket"));
    }
}
