package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 주인 넘기기 대역 — 일정·멤버·모임 기록 대역을 함께 바꾼다(실제 어댑터의 SQL과 같은 결과). */
public final class InMemoryTeamScheduleOwners implements TeamScheduleOwners {

    private final InMemoryScheduleRepository schedules;
    private final InMemoryScheduleMembers members;
    private final InMemoryTeamScheduleRecords records;

    public InMemoryTeamScheduleOwners(
            InMemoryScheduleRepository schedules,
            InMemoryScheduleMembers members,
            InMemoryTeamScheduleRecords records) {
        this.schedules = schedules;
        this.members = members;
        this.records = records;
    }

    @Override
    public void handOver(UUID scheduleId, UUID from, UUID to, Instant at) {
        Schedule schedule = schedules
                .findByIdAndUserId(scheduleId, from)
                .orElseThrow(() -> new IllegalStateException("not owned by " + from));
        ScheduleMember member =
                members.find(scheduleId, to).orElseThrow(() -> new IllegalStateException(to + " is not a member"));
        members.remove(scheduleId, to);
        schedules.given(new Schedule(
                schedule.id(),
                to,
                schedule.title(),
                schedule.description(),
                schedule.startAt(),
                schedule.endAt(),
                schedule.allDay(),
                schedule.timezone(),
                schedule.location(),
                schedule.color(),
                schedule.categoryId(),
                schedule.source(),
                schedule.readOnly(),
                schedule.interpretationId(),
                schedule.origin(),
                ExternalCalendarLink.none(),
                schedule.status(),
                member.reminderMinutesBeforeList(),
                schedule.recurrence(),
                schedule.recurrenceEndAt(),
                schedule.recurrenceWeekdays(),
                schedule.anniversarySinceYear(),
                schedule.milestoneDays()));
        records.owner(scheduleId, to, at);
    }
}
