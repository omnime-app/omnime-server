package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 하위 작업 제안이 묻는 것을 시험이 정한다. 기본은 작업 카테고리가 있고, 한도 10, 제목 40자다. */
public class InMemoryScheduleStepsLookup implements ScheduleStepsLookup {

    private final Map<UUID, List<StepLine>> steps = new HashMap<>();
    private final Map<UUID, Integer> maxStepsOn = new HashMap<>();
    private boolean hasTodoCategory = true;
    private int maxSteps = 10;

    public InMemoryScheduleStepsLookup withoutTodoCategory() {
        hasTodoCategory = false;
        return this;
    }

    public InMemoryScheduleStepsLookup withMaxSteps(int max) {
        maxSteps = max;
        return this;
    }

    /** 그 일정만 한도가 다르다 — 소유자의 요금제가 부른 사람과 다른 경우. */
    public InMemoryScheduleStepsLookup withMaxStepsOn(UUID scheduleId, int max) {
        maxStepsOn.put(scheduleId, max);
        return this;
    }

    public InMemoryScheduleStepsLookup withSteps(UUID scheduleId, List<StepLine> lines) {
        steps.put(scheduleId, new ArrayList<>(lines));
        return this;
    }

    @Override
    public boolean hasTodoCategory(UUID userId) {
        return hasTodoCategory;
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
    public int maxStepsOn(UUID userId, UUID scheduleId) {
        return maxStepsOn.getOrDefault(scheduleId, maxSteps);
    }

    @Override
    public int maxTitleLength() {
        return 40;
    }
}
