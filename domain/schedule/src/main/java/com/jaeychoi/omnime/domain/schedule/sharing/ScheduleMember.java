package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 일정에 함께하는 사람 하나(소유자 제외). 카테고리와 알림은 <b>이 사람의 것</b>이다 — 카테고리는 사람마다 자기 것이라
 * 소유자의 것을 보여 줄 수 없고, 알림은 받는 사람이 정한다.
 *
 * @param categoryId 이 사람의 카테고리. 비어 있으면 카테고리 없음
 */
public record ScheduleMember(
        UUID scheduleId,
        UUID userId,
        ScheduleRole role,
        UUID categoryId,
        List<Integer> reminderMinutesBeforeList,
        Instant joinedAt) {

    public ScheduleMember {
        reminderMinutesBeforeList =
                reminderMinutesBeforeList == null ? List.of() : List.copyOf(reminderMinutesBeforeList);
    }

    /**
     * 이 사람이 보는 그 일정. 카테고리·알림을 이 사람의 것으로 갈아 끼우고, 기기 캘린더와의 짝({@code externalCalendar})은
     * 비운다 — 소유자의 기기가 만든 짝이라 이 사람의 기기에는 없는 이벤트를 가리킨다.
     */
    public Schedule sees(Schedule schedule) {
        return new Schedule(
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
                categoryId,
                schedule.source(),
                schedule.interpretationId(),
                schedule.origin(),
                ExternalCalendarLink.none(),
                schedule.status(),
                reminderMinutesBeforeList,
                schedule.recurrence(),
                schedule.recurrenceEndAt(),
                schedule.recurrenceWeekdays(),
                schedule.anniversarySinceYear(),
                schedule.milestoneDays());
    }
}
