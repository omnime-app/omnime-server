package com.jaeychoi.omnime.domain.schedule;

import java.time.OffsetDateTime;
import java.util.List;

/** 일정 생성 입력. 이 CRUD 범위에서 생성되는 일정은 항상 {@link ScheduleSource#MANUAL}이다. */
public record NewSchedule(
        String title,
        String description,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        String timezone,
        String location,
        String color,
        List<Integer> reminderMinutesBeforeList) {

    public NewSchedule {
        reminderMinutesBeforeList =
                reminderMinutesBeforeList == null ? List.of() : List.copyOf(reminderMinutesBeforeList);
    }
}
