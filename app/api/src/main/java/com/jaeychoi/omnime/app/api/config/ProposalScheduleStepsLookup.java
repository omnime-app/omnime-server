package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepLine;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepLimit;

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
    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    private final UserTimezoneResolver timezones;
    private final Clock clock;

    @Override
    public boolean hasTodoCategory(UUID userId) {
        return categories.findAllByUserId(userId).stream().anyMatch(category -> category.type() == CategoryType.TODO);
    }

    /**
     * 지금 목록과 해낸 여부. 반복 일정의 해낸 여부는 "지금 회차"(사용자 시간대 오늘을 포함해 그 뒤로 시작하는 첫 회차)의
     * 체크다 — 목록은 계열이 함께 쓰고 체크는 회차마다다.
     */
    @Override
    public List<StepLine> stepsOf(UUID userId, UUID scheduleId) {
        Optional<Schedule> recurring = schedules
                .findByIdAndUserId(scheduleId, userId)
                .filter(schedule -> schedule.recurrence() != ScheduleRecurrence.NONE);
        List<ScheduleStep> steps;
        if (recurring.isPresent()) {
            ZoneId zone = timezones.timezoneOf(userId);
            LocalDate key = occurrenceOverrides.currentKey(recurring.get(), zone, LocalDate.now(clock.withZone(zone)));
            steps = listScheduleSteps.forOccurrence(recurring.get(), key);
        } else {
            steps = listScheduleSteps.forSchedule(scheduleId);
        }
        return steps.stream()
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
