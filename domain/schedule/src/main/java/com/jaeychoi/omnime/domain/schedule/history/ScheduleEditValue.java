package com.jaeychoi.omnime.domain.schedule.history;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;

/**
 * 바뀐 칸 하나의 앞 또는 뒤 값. 칸마다 쓰는 자리가 다르고 나머지는 비어 있다({@link ScheduleEditField}가 칸마다 적는다). 칸마다 모양이 다른
 * 값을 한 모양으로 싣는 것은 앱이 한 타입으로 읽게 하려는 것이다.
 *
 * <p>시각은 저장된 순간과 오프셋 그대로다. 종일이면 그 날의 시작이고, 날을 세는 시간대는 {@code timezone}이다.
 */
public record ScheduleEditValue(
        String title,
        String location,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        Boolean allDay,
        String timezone,
        String recurrence,
        List<Integer> recurrenceWeekdays,
        OffsetDateTime recurrenceEndAt,
        String categoryType,
        List<String> stepTitles,
        LocalDate occurrenceDate,
        Boolean cancelled,
        Boolean participantsCanEdit) {

    public ScheduleEditValue {
        recurrenceWeekdays = recurrenceWeekdays == null ? null : List.copyOf(recurrenceWeekdays);
        stepTitles = stepTitles == null ? null : List.copyOf(stepTitles);
    }

    /** 모임 일정 칸({@code participantsCanEdit}) 없이 — 일정 내용의 칸. */
    public ScheduleEditValue(
            String title,
            String location,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String timezone,
            String recurrence,
            List<Integer> recurrenceWeekdays,
            OffsetDateTime recurrenceEndAt,
            String categoryType,
            List<String> stepTitles,
            LocalDate occurrenceDate,
            Boolean cancelled) {
        this(
                title,
                location,
                startAt,
                endAt,
                allDay,
                timezone,
                recurrence,
                recurrenceWeekdays,
                recurrenceEndAt,
                categoryType,
                stepTitles,
                occurrenceDate,
                cancelled,
                null);
    }

    /** 모임 일정의 "참여자도 수정할 수 있어요". */
    public static ScheduleEditValue participantsCanEdit(boolean participantsCanEdit) {
        return new ScheduleEditValue(
                null, null, null, null, null, null, null, null, null, null, null, null, null, participantsCanEdit);
    }

    public static ScheduleEditValue title(String title) {
        return new ScheduleEditValue(title, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    public static ScheduleEditValue location(String location) {
        return location == null
                ? null
                : new ScheduleEditValue(
                        null, location, null, null, null, null, null, null, null, null, null, null, null);
    }

    public static ScheduleEditValue time(
            OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay, String timezone) {
        return new ScheduleEditValue(
                null, null, startAt, endAt, allDay, timezone, null, null, null, null, null, null, null);
    }

    public static ScheduleEditValue recurrence(String recurrence, List<Integer> weekdays, OffsetDateTime endAt) {
        return new ScheduleEditValue(
                null, null, null, null, null, null, recurrence, weekdays, endAt, null, null, null, null);
    }

    public static ScheduleEditValue categoryType(String categoryType) {
        return categoryType == null
                ? null
                : new ScheduleEditValue(
                        null, null, null, null, null, null, null, null, null, categoryType, null, null, null);
    }

    public static ScheduleEditValue steps(List<String> titles) {
        return new ScheduleEditValue(null, null, null, null, null, null, null, null, null, null, titles, null, null);
    }

    /** 회차 하나의 예외. 예외가 없으면(계열 그대로) 날짜만 있다. */
    public static ScheduleEditValue occurrence(LocalDate date, OccurrenceOverride override) {
        if (override == null) {
            return new ScheduleEditValue(null, null, null, null, null, null, null, null, null, null, null, date, null);
        }
        return new ScheduleEditValue(
                override.title(),
                override.location(),
                override.startAt(),
                override.endAt(),
                override.allDay(),
                null,
                null,
                null,
                null,
                null,
                null,
                date,
                override.cancelled() ? Boolean.TRUE : null);
    }

    /** 장소를 뺀 값 — 장소를 가린 사람에게 회차 예외를 보일 때. */
    ScheduleEditValue withoutLocation() {
        return new ScheduleEditValue(
                title,
                null,
                startAt,
                endAt,
                allDay,
                timezone,
                recurrence,
                recurrenceWeekdays,
                recurrenceEndAt,
                categoryType,
                stepTitles,
                occurrenceDate,
                cancelled,
                participantsCanEdit);
    }
}
