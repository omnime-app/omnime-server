package com.jaeychoi.omnime.domain.admin.usage;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** "얼마나 쓰나"에 답하는 한 묶음. */
public record Usage(
        MetricWindow window, List<String> engagedEvents, List<ActiveUsersDay> days, ActiveVersusEngaged summary) {}
