package com.jaeychoi.omnime.domain.admin.usage;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 탭 안에서 무엇을 하는지. {@code actions}의 순서가 화면 순서다. */
public record TabActions(MetricWindow window, EventFilter filter, List<TabAction> actions) {}
