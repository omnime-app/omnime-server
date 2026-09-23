package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepLine;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleStepLimit;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleSteps;

import lombok.RequiredArgsConstructor;

/**
 * 하위 작업 제안이 묻는 것을 카테고리·일정·요금제에서 읽는다. {@code domain:interpretation}이 셋을 모두 몰라도
 * 되게 여기서 엮는다.
 */
@RequiredArgsConstructor
final class ProposalScheduleStepsLookup implements ScheduleStepsLookup {

    private final ScheduleCategoryRepository categories;
    private final ListScheduleSteps listScheduleSteps;
    private final ScheduleStepLimit stepLimit;
    private final int maxTitleLength;

    @Override
    public boolean hasTaskCategory(UUID userId) {
        return categories.findAllByUserId(userId).stream().anyMatch(category -> category.type() == CategoryType.TASK);
    }

    @Override
    public List<StepLine> stepsOf(UUID userId, UUID scheduleId) {
        return listScheduleSteps.forSchedule(scheduleId).stream()
                .map(step -> new StepLine(step.title(), step.isDone()))
                .toList();
    }

    @Override
    public int maxStepsFor(UUID userId) {
        return stepLimit.maxStepsFor(userId);
    }

    @Override
    public int maxTitleLength() {
        return maxTitleLength;
    }
}
