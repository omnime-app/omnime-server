package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.split.AnalyzedSchedule;
import com.jaeychoi.omnime.domain.interpretation.ai.split.AnalyzedScheduleLookup;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepLimit;

import lombok.RequiredArgsConstructor;

/**
 * 분석할 일정을 <b>부른 사람이 보는 모습으로</b> 읽는다 — 함께 편집하는 사람에게 가린 칸(장소·하위 작업)은 모델에게도 가지
 * 않는다. {@code domain:interpretation}과 {@code domain:schedule}·{@code domain:category}를 함께 아는 곳이 여기뿐이다.
 *
 * <p>종류의 성격은 소유자의 것이다(함께하는 사람의 종류 칸은 그 사람의 분류다). 남은 하위 작업 자리는 소유자의 요금제로 잰다 —
 * 채우는 일정이 소유자의 것이다.
 */
@RequiredArgsConstructor
final class ProposalAnalyzedSchedules implements AnalyzedScheduleLookup {

    private final ViewSchedule viewSchedule;
    private final ScheduleCategoryRepository categories;
    private final ListScheduleSteps listScheduleSteps;
    private final ScheduleStepLimit stepLimit;

    @Override
    public Optional<AnalyzedSchedule> find(UUID userId, UUID scheduleId) {
        ViewedSchedule viewed;
        try {
            viewed = viewSchedule.view(userId, scheduleId);
        } catch (ScheduleNotFoundException gone) {
            return Optional.empty();
        }
        Schedule schedule = viewed.schedule();
        if (!viewed.access().role().canEdit() || schedule.status() != ScheduleStatus.ACTIVE || schedule.isReadOnly()) {
            return Optional.empty();
        }
        UUID ownerId = viewed.access().ownerId();
        List<ScheduleStep> steps = listScheduleSteps.forSchedule(scheduleId);
        List<String> visible = viewed.hidden().applyToSteps(steps).stream()
                .map(ScheduleStep::title)
                .toList();
        return Optional.of(new AnalyzedSchedule(
                schedule.title(),
                schedule.startAt(),
                schedule.endAt(),
                schedule.allDay(),
                kindOf(viewed, ownerId),
                schedule.recurrence() == ScheduleRecurrence.NONE
                        ? null
                        : schedule.recurrence().name(),
                schedule.location(),
                visible,
                stepLimit.maxStepsFor(ownerId) - steps.size()));
    }

    private String kindOf(ViewedSchedule viewed, UUID ownerId) {
        if (!viewed.access().isOwner()) {
            return viewed.ownerCategoryType();
        }
        UUID categoryId = viewed.schedule().categoryId();
        return categoryId == null
                ? null
                : categories
                        .findByIdAndUserId(categoryId, ownerId)
                        .map(ScheduleCategory::type)
                        .map(Enum::name)
                        .orElse(null);
    }
}
