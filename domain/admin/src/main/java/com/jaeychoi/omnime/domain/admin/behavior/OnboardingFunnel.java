package com.jaeychoi.omnime.domain.admin.behavior;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 이탈 지점 › 온보딩. 단계는 {@code started → calendar → assistant → types → completed}다({@link GetOnboardingFunnel}). */
public record OnboardingFunnel(MetricWindow window, EventFilter filter, List<FunnelStep> steps) {}
