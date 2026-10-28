package com.jaeychoi.omnime.app.api.config;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.AnalyzedTeam;
import com.jaeychoi.omnime.domain.interpretation.ai.split.AnalyzedSchedule;
import com.jaeychoi.omnime.domain.interpretation.ai.split.AnalyzedScheduleLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepLimit;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 분석할 일정을 <b>부른 사람이 보는 모습으로</b> 읽는다 — 함께 편집하는 사람에게 가린 칸(장소·하위 작업)은 모델에게도 가지
 * 않는다. {@code domain:interpretation}과 {@code domain:schedule}·{@code domain:category}를 함께 아는 곳이 여기뿐이다.
 *
 * <p>종류의 성격은 소유자의 것이다(함께하는 사람의 종류 칸은 그 사람의 분류다). 남은 하위 작업 자리는 소유자의 요금제로 잰다 —
 * 채우는 일정이 소유자의 것이다. 종류는 소유자만 바꾸고, 가린 칸은 바꾸지도 못한다 — 그런 고치기와, 종류를 바꿔야 담을 수 있는 하위 작업은
 * 내밀지 않게 알린다.
 */
@RequiredArgsConstructor
final class ProposalAnalyzedSchedules implements AnalyzedScheduleLookup {

    private final ViewSchedule viewSchedule;
    private final ScheduleCategoryRepository categories;
    private final ListScheduleSteps listScheduleSteps;
    private final ScheduleStepLimit stepLimit;
    /** 여정이면 지금 코스 — 분석이 있는 곳을 다시 내밀지 않게 모델에게 보여 준다. */
    private final ItineraryCourses courses;
    /** 모임 일정이면 그 모임·대상·참여자 수정 허용 — 분석의 새 일정이 이 모임의 것이 된다. */
    private final TeamScheduleRecords teamRecords;

    private final ScheduleMembers members;

    @Override
    public Optional<AnalyzedSchedule> find(UUID userId, UUID scheduleId) {
        ViewedSchedule viewed;
        try {
            viewed = viewSchedule.view(userId, scheduleId);
        } catch (ScheduleNotFoundException gone) {
            return Optional.empty();
        }
        Schedule schedule = viewed.schedule();
        if (!viewed.access().canEdit() || schedule.status() != ScheduleStatus.ACTIVE || schedule.isReadOnly()) {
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
                stepsWritable(viewed, ownerId) ? stepLimit.maxStepsFor(ownerId) - steps.size() : 0,
                viewed.access().isOwner(),
                !viewed.hidden().hides(HiddenField.LOCATION),
                stopsOf(userId, scheduleId, kindOf(viewed, ownerId)),
                teamOf(scheduleId).orElse(null)));
    }

    /**
     * 모임 일정이면 그 모임 쪽 사실. 멤버 모두에게 간 일정이 아니면 참여자를 함께 싣는다 — 이미 참여한 사람(멤버 줄)과 아직 답하지 않은
     * 초대받은 사람이다. 고른 사람은 답하기 전까지 초대 줄로만 있어 멤버 줄만 보면 빠진다. 거절·취소한 사람은 넣지 않는다.
     */
    private Optional<AnalyzedTeam> teamOf(UUID scheduleId) {
        return teamRecords.teamOf(scheduleId).map(team -> {
            boolean everyone = team.audience() == TeamAudience.ALL;
            if (everyone) {
                return new AnalyzedTeam(team.teamId(), true, List.of(), team.participantsCanEdit());
            }
            Set<UUID> participants = new LinkedHashSet<>();
            members.membersOf(scheduleId).forEach(member -> participants.add(member.userId()));
            teamRecords.requestsFor(scheduleId).stream()
                    .filter(request ->
                            request.kind() == TeamRequestKind.INVITE && request.status() == TeamRequestStatus.PENDING)
                    .forEach(request -> participants.add(request.userId()));
            return new AnalyzedTeam(team.teamId(), false, List.copyOf(participants), team.participantsCanEdit());
        });
    }

    /** 여정이면 코스의 곳 이름, 차례대로. 여정이 아니거나 코스를 고칠 수 없으면 비어 있다({@code null}) — 코스 제안을 내밀지 않는다. */
    private List<String> stopsOf(UUID userId, UUID scheduleId, String kind) {
        if (!CategoryType.ITINERARY.name().equals(kind)) {
            return null;
        }
        return courses.courseOf(userId, scheduleId)
                .map(course ->
                        course.stops().stream().map(CourseStopLine::title).toList())
                .orElse(null);
    }

    /**
     * 부른 사람이 이 일정에 하위 작업을 더할 수 있는가. 가린 사람은 안 된다. 할 일이 아닌 일정이면 소유자만 된다 — 소유자에게는
     * "종류를 할 일로 바꾼 뒤 고르기"를 내밀지만, 종류는 소유자만 바꾼다.
     */
    private boolean stepsWritable(ViewedSchedule viewed, UUID ownerId) {
        if (viewed.access().isOwner()) {
            return true;
        }
        return !viewed.hidden().hides(HiddenField.STEPS)
                && CategoryType.TODO.name().equals(kindOf(viewed, ownerId));
    }

    private String kindOf(ViewedSchedule viewed, UUID ownerId) {
        UUID categoryId = viewed.schedule().categoryId();
        if (!viewed.access().isOwner() || categoryId == null) {
            // 모임 일정은 주인에게도 종류가 없고 성격이 일정에 적혀 있다(ViewSchedule이 채운다).
            return viewed.ownerCategoryType();
        }
        return categories
                .findByIdAndUserId(categoryId, ownerId)
                .map(ScheduleCategory::type)
                .map(Enum::name)
                .orElse(null);
    }
}
