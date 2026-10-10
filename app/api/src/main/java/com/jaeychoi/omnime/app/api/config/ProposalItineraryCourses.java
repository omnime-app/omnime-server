package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;
import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.domain.schedule.course.CourseStops;
import com.jaeychoi.omnime.domain.schedule.model.ItineraryDays;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 코스 고치기 제안이 묻는 여정과 코스를 일정·공유·코스에서 읽는다. {@code domain:interpretation}이 셋을 몰라도 되게 여기서 엮는다.
 *
 * <p><b>여정인지는 소유자의 종류로 본다</b> — 함께하는 일정에는 그 사람의 종류가 끼워져 있지만, 코스는 소유자 종류의 성격이 여정일
 * 때만 보인다(앱의 일정 응답과 같은 기준). 편집 자리가 아니면(보기만·체크만, 참여자 편집이 꺼진 모임 일정의 참여자) 없는 것으로
 * 친다 — 고칠 수 없는 코스를 대상으로 내밀면 수락이 403으로 끝난다.
 */
@RequiredArgsConstructor
final class ProposalItineraryCourses implements ItineraryCourses {

    private final ScheduleRepository schedules;
    private final ScheduleMembers members;
    private final ItineraryCategories itineraries;
    private final CourseStops courseStops;
    /** 내가 주인인 모임 여정 — 모임 일정에는 종류가 없어 종류로는 찾지 못한다. */
    private final TeamScheduleRecords teamRecords;

    /** 모임 일정을 모르는 조립(시험). */
    ProposalItineraryCourses(
            ScheduleRepository schedules,
            ScheduleMembers members,
            ItineraryCategories itineraries,
            CourseStops courseStops) {
        this(schedules, members, itineraries, courseStops, TeamScheduleRecords.NONE);
    }

    @Override
    public Optional<ItineraryCourse> courseOf(UUID userId, UUID scheduleId) {
        return itineraryOf(userId, scheduleId).map(schedule -> courseOf(schedule, courseStops.of(schedule.id())));
    }

    /** 가진 여정과 함께 편집하는 여정 중 마지막 날이 오늘 이후인 것. 코스는 한 번에 읽는다. */
    @Override
    public List<ItineraryCourse> ongoingOrUpcoming(UUID userId, LocalDate today) {
        List<Schedule> found = new ArrayList<>();
        for (UUID categoryId : itineraries.idsFor(userId)) {
            found.addAll(schedules.findAllByCategoryId(userId, categoryId));
        }
        Set<UUID> teamItineraries = teamRecords.ownedOfTypes(userId, Set.of(TeamCategoryType.ITINERARY));
        if (!teamItineraries.isEmpty()) {
            found.addAll(schedules.findAllByIdInAndUserId(teamItineraries, userId));
        }
        for (ScheduleMember member : teamRecords.grantedRoles(members.joinedBy(userId))) {
            if (member.role().canEdit()) {
                itineraryOf(userId, member.scheduleId()).ifPresent(found::add);
            }
        }
        List<Schedule> current = found.stream()
                .filter(schedule -> !ItineraryDays.of(schedule).last().isBefore(today))
                .toList();
        Map<UUID, List<CourseStop>> courses = courseStops.of(idsOf(current));
        return current.stream()
                .map(schedule -> courseOf(schedule, courses.getOrDefault(schedule.id(), List.of())))
                .toList();
    }

    /** 부른 사람이 코스를 고칠 수 있는 여정. 소유자의 일정을 소유자의 종류로 본다. */
    private Optional<Schedule> itineraryOf(UUID userId, UUID scheduleId) {
        Optional<ScheduleAccess> access = members.accessOf(scheduleId, userId);
        if (access.isEmpty() || !access.get().canEdit() || !participantMayEdit(access.get())) {
            return Optional.empty();
        }
        UUID ownerId = access.get().ownerId();
        return schedules
                .findByIdAndUserId(scheduleId, ownerId)
                .filter(schedule -> itineraries.isItinerary(ownerId, schedule));
    }

    /** 참여자 편집이 꺼진 모임 일정의 참여자는 체크만 한다({@code ScheduleTeam#participantRole}). 주인은 늘 고친다. */
    private boolean participantMayEdit(ScheduleAccess access) {
        return access.isOwner()
                || teamRecords
                        .teamOf(access.scheduleId())
                        .map(team -> team.participantRole(access.role()).canEdit())
                        .orElse(true);
    }

    private static ItineraryCourse courseOf(Schedule schedule, List<CourseStop> stops) {
        ItineraryDays days = ItineraryDays.of(schedule);
        return new ItineraryCourse(
                schedule.id(),
                schedule.title(),
                schedule.startAt(),
                schedule.endAt(),
                days.first(),
                days.last(),
                stops.stream()
                        .map(stop ->
                                new CourseStopLine(stop.id(), stop.day(), stop.time(), stop.title(), stop.location()))
                        .toList());
    }

    private static Collection<UUID> idsOf(List<Schedule> found) {
        return found.stream().map(Schedule::id).distinct().toList();
    }
}
