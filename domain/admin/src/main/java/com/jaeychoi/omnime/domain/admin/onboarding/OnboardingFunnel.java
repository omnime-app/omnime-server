package com.jaeychoi.omnime.domain.admin.onboarding;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelBreakdown;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * "온보딩이 사람을 실제 사용까지 데려가나"에 답하는 한 묶음.
 *
 * <p><b>두 갈래로 나눈다.</b> 체험을 건너뛴 사람도 온보딩을 끝낼 수 있어서, 체험 단계와 완료 단계를 한 줄에
 * 세우면 뒤 단계가 앞 단계의 일부가 아니게 된다. 각 갈래 안에서는 언제나 좁아진다.
 *
 * <p>{@code followUpDays}는 완료 갈래의 마지막 단계가 완료 뒤 얼마 동안을 보는지다. 기간 끝에 가까이
 * 끝낸 사람은 아직 그만큼 지나지 않았을 수 있다.
 */
public record OnboardingFunnel(
        MetricWindow window,
        FunnelMode mode,
        EventFilter filter,
        List<FunnelStep> trial,
        List<FunnelStep> completion,
        long followUpDays,
        List<FunnelBreakdown> breakdowns) {}
