package com.jaeychoi.omnime.domain.schedule.lunar;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/** 음력 시험이 함께 쓰는 일정 만들기. 시간대는 서울, 시작은 그날 오전 9시(종일이면 0시부터 하루)다. */
final class LunarSchedules {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private LunarSchedules() {}

    static ScheduleLunar korean(int month, int day, boolean leap) {
        return new ScheduleLunar(LunarCalendarKind.KOREAN, month, day, leap);
    }

    static Schedule lunar(LocalDate start, ScheduleLunar lunar, ScheduleRecurrence recurrence) {
        return lunar(start, lunar, recurrence, false, null);
    }

    static Schedule lunar(
            LocalDate start, ScheduleLunar lunar, ScheduleRecurrence recurrence, boolean allDay, Integer sinceYear) {
        OffsetDateTime startAt = allDay
                ? start.atStartOfDay(SEOUL).toOffsetDateTime()
                : start.atTime(9, 0).atZone(SEOUL).toOffsetDateTime();
        OffsetDateTime endAt = allDay ? startAt.plusDays(1) : startAt.plusHours(1);
        return Schedule.create(
                UUID.randomUUID(),
                new NewSchedule(
                        "엄마 생신",
                        null,
                        startAt,
                        endAt,
                        allDay,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        null,
                        ExternalCalendarLink.none(),
                        List.of(),
                        sinceYear,
                        List.of(),
                        lunar));
    }
}
