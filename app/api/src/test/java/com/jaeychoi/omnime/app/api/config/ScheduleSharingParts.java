package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;

import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ReviseCourse;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 제안 반영기({@link ProposalScheduleMutator})가 받는 공유 부품을 한 저장소 위에 조립한다. 함께하는 사람이 없는 시험에서는 모든
 * 일정이 부른 사람의 것이라 소유자 길로만 간다 — 운영과 같은 부품이 그 판정을 한다.
 */
record ScheduleSharingParts(
        InMemoryScheduleMembers members,
        ResolveScheduleAccess access,
        UpdateSharedSchedule update,
        EditSharedSchedule edit,
        /** 코스 고치기. 여정 종류가 없는 사람들이라 이 부품을 쓰는 시험에는 코스 고치기가 오지 않는다. */
        ProposalCourseEditor courseEditor) {

    static ScheduleSharingParts over(InMemoryScheduleRepository schedules) {
        Clock clock = Clock.systemUTC();
        InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
        ResolveScheduleAccess access = new ResolveScheduleAccess(members);
        EditSharedSchedule edit = new EditSharedSchedule(access, members, clock);
        InMemoryCourseStops courseStops = new InMemoryCourseStops();
        ItineraryCategories noItineraries = ItineraryCategories.NONE;
        CourseStopLimits limits = new CourseStopLimits(100, 40, 100, 200);
        return new ScheduleSharingParts(
                members,
                access,
                new UpdateSharedSchedule(
                        access,
                        schedules,
                        new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
                        members,
                        clock),
                edit,
                new ProposalCourseEditor(
                        access,
                        new ProposalItineraryCourses(schedules, members, noItineraries, courseStops),
                        new ReviseCourse(schedules, noItineraries, courseStops, limits, clock),
                        edit,
                        limits,
                        TransactionOperations.withoutTransaction()));
    }
}
