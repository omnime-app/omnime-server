package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 일정에 함께하는 사람 하나(소유자 제외). 알림은 <b>이 사람의 것</b>이다. 종류는 소유자만 정한다 — 이 사람에게는 소유자 종류의
 * 성격만 간다({@link ScheduleMembers#ownerCategoryTypesOf}).
 *
 * @param categoryId 예전에 이 사람이 고른 종류. 2026-09-26부터 읽지도 적지도 않는다 — 받은 사람의 종류 고르기를 없앴다
 * @param joinedVia 들어온 링크. 링크가 지워져도 남는다. 링크 없이 들어왔으면(계열 나누기로 옮겨 온 것 포함) 비어 있을 수 있다
 * @param hidden 이 사람에게 가린 칸. 들어올 때 링크에서 옮겨 적은 것이라 링크를 고치거나 지워도 바뀌지 않는다
 */
public record ScheduleMember(
        UUID scheduleId,
        UUID userId,
        ScheduleRole role,
        UUID categoryId,
        List<Integer> reminderMinutesBeforeList,
        Instant joinedAt,
        UUID joinedVia,
        HiddenFields hidden) {

    public ScheduleMember {
        reminderMinutesBeforeList =
                reminderMinutesBeforeList == null ? List.of() : List.copyOf(reminderMinutesBeforeList);
        hidden = hidden == null ? HiddenFields.none() : hidden;
    }

    /** 링크 없이, 가린 것 없이. */
    public ScheduleMember(
            UUID scheduleId,
            UUID userId,
            ScheduleRole role,
            UUID categoryId,
            List<Integer> reminderMinutesBeforeList,
            Instant joinedAt) {
        this(scheduleId, userId, role, categoryId, reminderMinutesBeforeList, joinedAt, null, HiddenFields.none());
    }

    /**
     * 이 사람이 보는 그 일정. 종류는 비우고(소유자의 것이라 보여 줄 수 없다) 알림은 이 사람의 것으로 갈아 끼우고, 기기 캘린더와의 짝({@code externalCalendar})은
     * 비운다 — 소유자의 기기가 만든 짝이라 이 사람의 기기에는 없는 이벤트를 가리킨다. 가린 칸(메모·장소)은 비운다.
     */
    public Schedule sees(Schedule schedule) {
        return hidden.applyTo(new Schedule(
                schedule.id(),
                schedule.userId(),
                schedule.title(),
                schedule.description(),
                schedule.startAt(),
                schedule.endAt(),
                schedule.allDay(),
                schedule.timezone(),
                schedule.location(),
                schedule.color(),
                null,
                schedule.source(),
                schedule.readOnly(),
                schedule.interpretationId(),
                schedule.origin(),
                ExternalCalendarLink.none(),
                schedule.status(),
                reminderMinutesBeforeList,
                schedule.recurrence(),
                schedule.recurrenceEndAt(),
                schedule.recurrenceWeekdays(),
                schedule.anniversarySinceYear(),
                schedule.milestoneDays(),
                schedule.rosterId(),
                schedule.personalShift()));
    }

    /** 자리만 바꾼 이 사람. */
    public ScheduleMember withRole(ScheduleRole newRole) {
        return new ScheduleMember(
                scheduleId, userId, newRole, categoryId, reminderMinutesBeforeList, joinedAt, joinedVia, hidden);
    }
}
