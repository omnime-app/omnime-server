package com.jaeychoi.omnime.domain.admin.onboarding;

import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelBreakdown;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 온보딩 체험이 어디서 끊기고, 끝낸 사람이 실제로 쓰기 시작하는지.
 *
 * <p><b>단계와 순서를 서버가 든다.</b> 이름은 앱이 보내는 그대로이고, 사람이 읽는 말로 옮기는 일만 콘솔이
 * 한다.
 */
@RequiredArgsConstructor
public class GetOnboardingFunnel {

    public static final String STARTED = "onboarding_started";
    public static final String COMPLETED = "onboarding_completed";

    /** 앱이 보내는 이벤트가 아니라 서버가 붙인 단계 이름이다. */
    public static final String FIRST_IMPORT = "first_import_after_onboarding";

    /**
     * 온보딩 밖에서 처음 가져오기를 하기까지 기다려 주는 시간. 온보딩이 가르친 것이 실제로 쓰였는지는
     * 입력할 거리가 생겼을 때 드러나고, 그런 순간이 오기까지 하루는 짧다.
     */
    public static final Duration FOLLOW_UP = Duration.ofDays(7);

    private static final List<FunnelStepDefinition> TRIAL = List.of(
            FunnelStepDefinition.single(STARTED),
            FunnelStepDefinition.single("onboarding_trial_shared"),
            FunnelStepDefinition.single("onboarding_trial_accepted"));

    private static final List<FunnelStepDefinition> COMPLETION =
            List.of(FunnelStepDefinition.single(STARTED), FunnelStepDefinition.single(COMPLETED));

    /** 어느 장면까지 왔나, 어느 묶음을 건너뛰나. 둘 다 단계의 형제라 좁아지는 줄에 세우지 않는다. */
    private static final List<Breakdown> BREAKDOWNS =
            List.of(new Breakdown("onboarding_scene_viewed", "scene"), new Breakdown("onboarding_skipped", "chapter"));

    private final FunnelRepository funnel;
    private final OnboardingFollowUpRepository followUps;

    public OnboardingFunnel of(MetricWindow window, FunnelMode mode, EventFilter filter) {
        FunnelStep firstImport =
                followUps.countFollowedWithin(FIRST_IMPORT, COMPLETED, "import_submitted", FOLLOW_UP, window, filter);
        return new OnboardingFunnel(
                window,
                mode,
                filter,
                funnel.countSteps(TRIAL, window, mode, filter),
                Stream.concat(funnel.countSteps(COMPLETION, window, mode, filter).stream(), Stream.of(firstImport))
                        .toList(),
                FOLLOW_UP.toDays(),
                BREAKDOWNS.stream()
                        .map(breakdown -> new FunnelBreakdown(
                                breakdown.name(),
                                breakdown.key(),
                                funnel.breakDownBy(breakdown.name(), breakdown.key(), window, filter)))
                        .toList());
    }

    private record Breakdown(String name, String key) {}
}
