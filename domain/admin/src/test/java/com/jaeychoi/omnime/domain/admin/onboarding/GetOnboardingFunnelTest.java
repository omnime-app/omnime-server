package com.jaeychoi.omnime.domain.admin.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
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

class GetOnboardingFunnelTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-09-10T00:00:00Z"), Instant.parse("2026-09-17T00:00:00Z"));

    private final List<List<FunnelStepDefinition>> askedSteps = new ArrayList<>();
    private final List<String> askedFollowUps = new ArrayList<>();

    private final GetOnboardingFunnel getOnboardingFunnel = new GetOnboardingFunnel(
            new FunnelRepository() {
                @Override
                public List<FunnelStep> countSteps(
                        List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                    askedSteps.add(steps);
                    return steps.stream()
                            .map(step -> new FunnelStep(step.name(), 1, 1))
                            .toList();
                }

                @Override
                public List<FunnelValueCount> breakDownBy(
                        String name, String propKey, MetricWindow window, EventFilter filter) {
                    return List.of();
                }
            },
            (stepName, anchor, follow, within, window, filter) -> {
                askedFollowUps.add(anchor + "->" + follow + "@" + within.toDays());
                return new FunnelStep(stepName, 1, 2);
            });

    @Test
    @DisplayName("체험 갈래는 시작 → Omnime을 고른 공유 → 체험 일정 추가다")
    void trialStepsFollowTheRehearsal() {
        getOnboardingFunnel.of(WINDOW, FunnelMode.INDEPENDENT, EventFilter.none());

        assertThat(askedSteps.get(0))
                .containsExactly(
                        FunnelStepDefinition.single("onboarding_started"),
                        FunnelStepDefinition.single("onboarding_trial_shared"),
                        FunnelStepDefinition.single("onboarding_trial_accepted"));
    }

    @Test
    @DisplayName("완료 갈래는 시작 → 완료 → 완료 뒤 7일 안의 첫 가져오기로 끝난다")
    void completionEndsWithTheFirstImportAfterOnboarding() {
        OnboardingFunnel funnel = getOnboardingFunnel.of(WINDOW, FunnelMode.SAME_SESSION, EventFilter.none());

        assertThat(funnel.completion())
                .extracting(FunnelStep::name)
                .containsExactly("onboarding_started", "onboarding_completed", GetOnboardingFunnel.FIRST_IMPORT);
        assertThat(askedFollowUps).containsExactly("onboarding_completed->import_submitted@7");
        assertThat(funnel.followUpDays()).isEqualTo(Duration.ofDays(7).toDays());
        assertThat(funnel.mode()).isEqualTo(FunnelMode.SAME_SESSION);
    }

    @Test
    @DisplayName("장면별 도달과 건너뛴 묶음은 단계가 아니라 분해로 나온다")
    void scenesAndSkipsAreBreakdowns() {
        OnboardingFunnel funnel = getOnboardingFunnel.of(WINDOW, FunnelMode.INDEPENDENT, EventFilter.none());

        assertThat(funnel.breakdowns())
                .extracting(FunnelBreakdown::name, FunnelBreakdown::key)
                .containsExactly(tuple("onboarding_scene_viewed", "scene"), tuple("onboarding_skipped", "chapter"));
    }
}
