package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;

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
        EditSharedSchedule edit) {

    static ScheduleSharingParts over(InMemoryScheduleRepository schedules) {
        Clock clock = Clock.systemUTC();
        InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
        ResolveScheduleAccess access = new ResolveScheduleAccess(members);
        return new ScheduleSharingParts(
                members,
                access,
                new UpdateSharedSchedule(
                        access,
                        schedules,
                        new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
                        members,
                        clock),
                new EditSharedSchedule(access, members, clock));
    }
}
