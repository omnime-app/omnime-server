package com.jaeychoi.omnime.domain.admin.behavior;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

class BehaviorFunnelsTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-10-01T00:00:00Z"), Instant.parse("2026-10-02T00:00:00Z"));

    @Test
    @DisplayName("온보딩은 시작 → 앱의 장면 순서 → 완료이고 단계마다 앞 단계 대비 비율이 붙는다")
    void onboardingFollowsTheAppSceneOrder() {
        List<BehaviorStep> asked = new ArrayList<>();
        OnboardingFunnel funnel =
                new GetOnboardingFunnel(events(asked, List.of(10L, 8L, 6L, 6L, 3L))).of(WINDOW, EventFilter.none());

        assertThat(asked)
                .extracting(BehaviorStep::event, step -> step.propValue().orElse(null))
                .containsExactly(
                        tuple("onboarding_started", null),
                        tuple("onboarding_scene_viewed", "calendar"),
                        tuple("onboarding_scene_viewed", "assistant"),
                        tuple("onboarding_scene_viewed", "types"),
                        tuple("onboarding_completed", null));
        assertThat(funnel.steps())
                .extracting(FunnelStep::name, step -> step.rate().orElse(null))
                .containsExactly(
                        tuple("started", null),
                        tuple("calendar", 0.8),
                        tuple("assistant", 0.75),
                        tuple("types", 1.0),
                        tuple("completed", 0.5));
    }

    @Test
    @DisplayName("AI 열고 보내기는 같은 세션 방식으로 세고, 보내지 않고 닫은 곳을 함께 싣는다")
    void aiSendCountsWithinTheSameSession() {
        List<FunnelMode> modes = new ArrayList<>();
        FunnelRepository funnel = new FunnelRepository() {
            @Override
            public List<FunnelStep> countSteps(
                    List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                modes.add(mode);
                return List.of(new FunnelStep("opened", 4, 9), new FunnelStep("sent", 1, 2));
            }

            @Override
            public List<FunnelValueCount> breakDownBy(
                    String name, String propKey, MetricWindow window, EventFilter filter) {
                return List.of();
            }
        };
        AiSendFunnel result =
                new GetAiSendFunnel(funnel, events(new ArrayList<>(), List.of())).of(WINDOW, EventFilter.none());

        assertThat(modes).containsExactly(FunnelMode.SAME_SESSION);
        assertThat(result.steps().get(1).rate()).contains(0.25);
        assertThat(result.abandonedEntries()).containsExactly(new AbandonedEntry("tab", 3, 5));
    }

    private static BehaviorEventRepository events(List<BehaviorStep> asked, List<Long> users) {
        return new BehaviorEventRepository() {
            @Override
            public Optional<Instant> measuredSince() {
                return Optional.empty();
            }

            @Override
            public long activeUsers(MetricWindow window, EventFilter filter) {
                return 0;
            }

            @Override
            public List<FunnelStep> countCumulative(List<BehaviorStep> steps, MetricWindow window, EventFilter filter) {
                asked.addAll(steps);
                List<FunnelStep> counted = new ArrayList<>();
                for (int i = 0; i < steps.size(); i++) {
                    counted.add(new FunnelStep(steps.get(i).name(), users.get(i), users.get(i)));
                }
                return counted;
            }

            @Override
            public List<AbandonedEntry> abandonedEntries(MetricWindow window, EventFilter filter) {
                return List.of(new AbandonedEntry("tab", 3, 5));
            }
        };
    }
}
