package com.jaeychoi.omnime.domain.admin.behavior;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 이탈 지점 › 온보딩. 시작 → 앱의 장면 순서(캘린더 → AI → 일정마다) → 완료.
 *
 * <p><b>단계는 앞 단계를 모두 거친 사람만 센다</b>({@link BehaviorEventRepository#countCumulative}). 그래서 언제나 좁아지고 차이가 곧
 * 이탈이다. 장면 이름은 앱이 한 번 내보낸 뒤 바꾸지 않기로 한 값이다({@code OnboardingStep.analyticsName}). 장면을 뒤로 넘겨 다시 봐도
 * 사람은 한 번이다.
 */
@RequiredArgsConstructor
public class GetOnboardingFunnel {

    static final List<BehaviorStep> STEPS = List.of(
            BehaviorStep.of("started", "onboarding_started"),
            BehaviorStep.where("calendar", "onboarding_scene_viewed", "scene", "calendar"),
            BehaviorStep.where("assistant", "onboarding_scene_viewed", "scene", "assistant"),
            BehaviorStep.where("types", "onboarding_scene_viewed", "scene", "types"),
            BehaviorStep.of("completed", "onboarding_completed"));

    private final BehaviorEventRepository events;

    public OnboardingFunnel of(MetricWindow window, EventFilter filter) {
        return new OnboardingFunnel(
                window, filter, FunnelStep.withRates(events.countCumulative(STEPS, window, filter)));
    }
}
