package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 하위 작업 제안이 묻는 것을 시험이 정한다. 기본은 작업 카테고리가 있고, 한도 10, 제목 40자다. */
public class InMemoryScheduleStepsLookup implements ScheduleStepsLookup {

    private final Map<UUID, List<StepLine>> steps = new HashMap<>();
    private boolean hasTaskCategory = true;
    private int maxSteps = 10;

    public InMemoryScheduleStepsLookup withoutTaskCategory() {
        hasTaskCategory = false;
        return this;
    }

    public InMemoryScheduleStepsLookup withMaxSteps(int max) {
        maxSteps = max;
        return this;
    }

    public InMemoryScheduleStepsLookup withSteps(UUID scheduleId, List<StepLine> lines) {
        steps.put(scheduleId, new ArrayList<>(lines));
        return this;
    }

    @Override
    public boolean hasTaskCategory(UUID userId) {
        return hasTaskCategory;
    }

    @Override
    public List<StepLine> stepsOf(UUID userId, UUID scheduleId) {
        return List.copyOf(steps.getOrDefault(scheduleId, List.of()));
    }

    @Override
    public int maxStepsFor(UUID userId) {
        return maxSteps;
    }

    @Override
    public int maxTitleLength() {
        return 40;
    }
}
