package com.jaeychoi.omnime.domain.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GetFunnelTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-09-10T00:00:00Z"), Instant.parse("2026-09-17T00:00:00Z"));

    private final List<List<FunnelStepDefinition>> askedSteps = new ArrayList<>();

    private final GetFunnel getFunnel = new GetFunnel(new FunnelRepository() {
        @Override
        public List<FunnelStep> countSteps(
                List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
            askedSteps.add(steps);
            return List.of();
        }

        @Override
        public List<FunnelValueCount> breakDownBy(
                String name, String propKey, MetricWindow window, EventFilter filter) {
            return List.of();
        }
    });

    @Test
    @DisplayName("입력 완료 단계는 가져오기 제출 또는 직접 만들기다")
    void inputCompletedIsImportSubmittedOrManualEventCreated() {
        Funnel funnel = getFunnel.of(WINDOW, FunnelMode.SAME_SESSION, EventFilter.none());

        assertThat(askedSteps.get(0))
                .containsExactly(
                        FunnelStepDefinition.single("add_button_expanded"),
                        FunnelStepDefinition.single("add_action_selected"),
                        new FunnelStepDefinition(
                                GetFunnel.INPUT_COMPLETED, List.of("import_submitted", "manual_event_created")),
                        FunnelStepDefinition.single("proposal_accepted"));
        assertThat(funnel.mode()).isEqualTo(FunnelMode.SAME_SESSION);
        assertThat(funnel.breakdowns())
                .extracting(FunnelBreakdown::name, FunnelBreakdown::key)
                .contains(tuple("add_action_selected", "action"));
    }

    @Test
    @DisplayName("모드는 비어 있으면 독립이고 대소문자와 구분자를 가리지 않으며 모르는 값은 거절한다")
    void parsesTheModeLeniently() {
        assertThat(FunnelMode.parse(null)).isEqualTo(FunnelMode.INDEPENDENT);
        assertThat(FunnelMode.parse("same-session")).isEqualTo(FunnelMode.SAME_SESSION);
        assertThat(FunnelMode.parse("SAME_SESSION")).isEqualTo(FunnelMode.SAME_SESSION);
        assertThatThrownBy(() -> FunnelMode.parse("sequential"))
                .isInstanceOf(EventFilter.InvalidEventFilterException.class);
    }

    @Test
    @DisplayName("최소 앱 버전은 점으로 나뉜 숫자만 받고 빈 값은 필터가 없는 것이다")
    void acceptsOnlyNumericMinimumVersions() {
        assertThat(EventFilter.of(" ", "", null, false)).isEqualTo(EventFilter.none());
        assertThat(EventFilter.of(null, "1.4.0", null, false).minAppVersion()).contains("1.4.0");
        assertThatThrownBy(() -> EventFilter.of(null, "1.4.0-beta", null, false))
                .isInstanceOf(EventFilter.InvalidEventFilterException.class);
        assertThatThrownBy(() -> EventFilter.of(null, "1.4'; DROP", null, false))
                .isInstanceOf(EventFilter.InvalidEventFilterException.class);
    }

    @Test
    @DisplayName("기기 종류는 대소문자를 가리지 않고 소문자로 맞추며 낱말이 아닌 값은 거절한다")
    void normalizesTheDeviceClass() {
        assertThat(EventFilter.of(null, null, " Pad ", false).deviceClass()).contains("pad");
        assertThat(EventFilter.of(null, null, "", false)).isEqualTo(EventFilter.none());
        assertThatThrownBy(() -> EventFilter.of(null, null, "pad'; DROP", false))
                .isInstanceOf(EventFilter.InvalidEventFilterException.class);
    }
}
