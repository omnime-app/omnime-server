package com.jaeychoi.omnime.domain.schedule.model;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 일정 생성 입력. 이 CRUD 범위에서 생성되는 일정은 항상 {@link ScheduleSource#MANUAL}이다.
 *
 * <p>{@code recurrence}를 주지 않으면 반복하지 않는 일정({@link ScheduleRecurrence#NONE})이다.
 */
public record NewSchedule(
        String title,
        String description,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        String timezone,
        String location,
        String color,
        java.util.UUID categoryId,
        List<Integer> reminderMinutesBeforeList,
        ScheduleRecurrence recurrence,
        OffsetDateTime recurrenceEndAt) {

    public NewSchedule {
        reminderMinutesBeforeList =
                reminderMinutesBeforeList == null ? List.of() : List.copyOf(reminderMinutesBeforeList);
        recurrence = recurrence == null ? ScheduleRecurrence.NONE : recurrence;
    }

    /** 카테고리도 반복도 없이 만든다. 무카테고리는 예외 상황이 아니라 정상 상태다. */
    public NewSchedule(
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String timezone,
            String location,
            String color,
            List<Integer> reminderMinutesBeforeList) {
        this(
                title,
                description,
                startAt,
                endAt,
                allDay,
                timezone,
                location,
                color,
                null,
                reminderMinutesBeforeList,
                ScheduleRecurrence.NONE,
                null);
    }
}
