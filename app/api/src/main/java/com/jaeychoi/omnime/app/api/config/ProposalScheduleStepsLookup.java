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
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepLimit;

import lombok.RequiredArgsConstructor;

/**
 * 하위 작업 제안이 묻는 것을 카테고리·일정·요금제에서 읽는다. {@code domain:interpretation}이 셋을 모두 몰라도
 * 되게 여기서 엮는다.
 *
 * <p>있는 일정에 관한 물음은 <b>일정 소유자</b>로 옮겨 답한다 — 함께 편집하는 사람이 불러도 하위 작업은 소유자의 일정에 붙고,
 * 한도는 소유자의 요금제다. 부른 사람이 닿지 못하는 일정은 빈 목록으로 답한다(찾기가 이미 걸렀다).
 */
@RequiredArgsConstructor
final class ProposalScheduleStepsLookup implements ScheduleStepsLookup {

    private final ScheduleCategoryRepository categories;
    private final ListScheduleSteps listScheduleSteps;
    private final ScheduleStepLimit stepLimit;
    private final int maxTitleLength;
    private final ScheduleRepository schedules;
    private final ScheduleMembers members;
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    private final UserTimezoneResolver timezones;
    private final Clock clock;

    @Override
    public boolean hasTodoCategory(UUID userId) {
        return categories.findAllByUserId(userId).stream().anyMatch(category -> category.type() == CategoryType.TODO);
    }

    @Override
    public int maxStepsFor(UUID userId) {
        return stepLimit.maxStepsFor(userId);
    }

    /**
     * 지금 목록과 해낸 여부. 반복 일정의 해낸 여부는 "지금 회차"(소유자 시간대 오늘을 포함해 그 뒤로 시작하는 첫 회차)의
     * 체크다 — 목록은 계열이 함께 쓰고 체크는 회차마다다. 반영할 때 체크를 적는 회차와 같은 규칙이다.
     */
    @Override
    public List<StepLine> stepsOf(UUID userId, UUID scheduleId) {
        Optional<Schedule> found = owned(userId, scheduleId);
        if (found.isEmpty()) {
            return List.of();
        }
        Schedule schedule = found.get();
        List<ScheduleStep> steps;
        if (schedule.recurrence() != ScheduleRecurrence.NONE) {
            ZoneId zone = timezones.timezoneOf(schedule.userId());
            LocalDate key = occurrenceOverrides.currentKey(schedule, zone, LocalDate.now(clock.withZone(zone)));
            steps = listScheduleSteps.forOccurrence(schedule, key);
        } else {
            steps = listScheduleSteps.forSchedule(scheduleId);
        }
        return steps.stream()
                .map(step -> new StepLine(step.title(), step.isDone()))
                .toList();
    }

    @Override
    public int maxStepsOn(UUID userId, UUID scheduleId) {
        UUID ownerId = members.accessOf(scheduleId, userId)
                .map(ScheduleAccess::ownerId)
                .orElse(userId);
        return stepLimit.maxStepsFor(ownerId);
    }

    @Override
    public int maxTitleLength() {
        return maxTitleLength;
    }

    /** 부른 사람이 소유하거나 함께하는 일정을 소유자의 것으로 읽는다. */
    private Optional<Schedule> owned(UUID userId, UUID scheduleId) {
        return members.accessOf(scheduleId, userId)
                .flatMap(access -> schedules.findByIdAndUserId(scheduleId, access.ownerId()));
    }
}
