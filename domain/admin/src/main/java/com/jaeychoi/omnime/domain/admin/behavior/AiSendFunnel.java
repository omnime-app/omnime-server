package com.jaeychoi.omnime.domain.admin.behavior;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 이탈 지점 › AI 열고 보내기. 단계는 {@code opened → sent}이고, 보내지 않고 닫은 것을 들어온 곳별로 함께 싣는다({@link GetAiSendFunnel}). */
public record AiSendFunnel(
        MetricWindow window, EventFilter filter, List<FunnelStep> steps, List<AbandonedEntry> abandonedEntries) {}
