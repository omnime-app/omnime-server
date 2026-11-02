package com.jaeychoi.omnime.domain.schedule.model;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;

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
        OffsetDateTime recurrenceEndAt,
        ExternalCalendarLink externalCalendar,
        List<Integer> recurrenceWeekdays,
        Integer anniversarySinceYear,
        List<Integer> milestoneDays,
        ScheduleLunar lunar) {

    /** 양력 일정 — 음력 칸이 생기기 전의 모든 길이 이 모양으로 만든다. */
    public NewSchedule(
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
            OffsetDateTime recurrenceEndAt,
            ExternalCalendarLink externalCalendar,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays) {
        this(
                title,
                description,
                startAt,
                endAt,
                allDay,
                timezone,
                location,
                color,
                categoryId,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                externalCalendar,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                null);
    }

    /** 기념일의 두 칸 없이 만드는 길. */
    public NewSchedule(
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
            OffsetDateTime recurrenceEndAt,
            ExternalCalendarLink externalCalendar,
            List<Integer> recurrenceWeekdays) {
        this(
                title,
                description,
                startAt,
                endAt,
                allDay,
                timezone,
                location,
                color,
                categoryId,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                externalCalendar,
                recurrenceWeekdays,
                null,
                List.of());
    }

    /**
     * 요일 없이 만드는 길. <b>매주가 아니면 고를 요일이 없고</b>, 매주여도 비워 두면 시작일의
     * 요일로 읽힌다 — 지금까지의 동작이 그것이다.
     */
    public NewSchedule(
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
            OffsetDateTime recurrenceEndAt,
            ExternalCalendarLink externalCalendar) {
        this(
                title,
                description,
                startAt,
                endAt,
                allDay,
                timezone,
                location,
                color,
                categoryId,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                externalCalendar,
                List.of(),
                null,
                List.of());
    }

    public NewSchedule {
        // **{@code List.copyOf}로 베끼지 않는다.** 그것은 원소에 {@code null}이 섞이면 그 자리에서
        // NPE를 던지는데, 그러면 오프셋을 판정하는 {@code Schedule}의 검사에 닿기도 전에 500이 된다 —
        // 같은 목록의 {@code -5}는 400인데 {@code null}만 500이었다. 여기서는 방어 복사만 하고
        // 판정은 판정하는 자리에 맡긴다.
        reminderMinutesBeforeList = reminderMinutesBeforeList == null
                ? List.of()
                : Collections.unmodifiableList(new ArrayList<>(reminderMinutesBeforeList));
        recurrence = recurrence == null ? ScheduleRecurrence.NONE : recurrence;
        externalCalendar = externalCalendar == null ? ExternalCalendarLink.none() : externalCalendar;
        color = ScheduleColor.validated(color);
    }

    /** 외부 캘린더와 짝지어지지 않은 일정. 앱에서 손으로 만든 것이 전부 여기다. */
    public NewSchedule(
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
        this(
                title,
                description,
                startAt,
                endAt,
                allDay,
                timezone,
                location,
                color,
                categoryId,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                ExternalCalendarLink.none());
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

    /** 음력으로 고른 같은 입력. {@code null}이면 양력이다. 시작 날과 맞는지는 일정을 만들 때 본다({@code Schedule#create}). */
    public NewSchedule withLunar(ScheduleLunar newLunar) {
        return new NewSchedule(
                title,
                description,
                startAt,
                endAt,
                allDay,
                timezone,
                location,
                color,
                categoryId,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                externalCalendar,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                newLunar);
    }
}
