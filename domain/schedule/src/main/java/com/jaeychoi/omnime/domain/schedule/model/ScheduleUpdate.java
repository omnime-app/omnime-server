package com.jaeychoi.omnime.domain.schedule.model;

import java.time.OffsetDateTime;
import java.util.List;

import com.jaeychoi.omnime.domain.schedule.lunar.LunarEdit;

/**
 * 일정 부분 수정 요청. {@code null} 필드는 값을 그대로 둔다는 뜻이다.
 *
 * <p>{@code reminderMinutesBeforeList}는 예외적으로 준 경우 통째로 교체한다(빈 리스트를 주면
 * 알림을 전부 지운다는 뜻).
 *
 * <p>{@code categoryId}도 {@code null}이 "그대로 두기"라서 무카테고리로 되돌릴 수단이 없다.
 * 그래서 {@code clearCategory}를 따로 둔다. 이 값이 참이면 {@code categoryId}는 무시된다.
 *
 * <p>반복을 없애려면 {@code recurrence}에 {@link ScheduleRecurrence#NONE}을 명시한다. 그러면
 * {@code recurrenceEndAt}은 뜻을 잃으므로 함께 비워진다.
 *
 * <p>{@code externalCalendar}에도 같은 문제가 있어 {@code clearExternalCalendar}를 따로 둔다.
 * 동기화를 끄거나 외부에서 그 이벤트가 사라지면 짝이 떨어져야 하는데, {@code null}이 "그대로 두기"이면
 * 한 번 걸린 짝을 영영 떼지 못한다.
 *
 * <p>{@code recurrenceEndAt}에도 {@code categoryId}와 같은 문제가 있다 — {@code null}이 "그대로
 * 두기"라, 반복은 그대로 두고 끝나는 날만 없애는(계속 반복) 수정을 표현할 길이 없다. 그래서
 * {@code clearRecurrenceEndAt}을 따로 둔다. 이 값이 참이면 {@code recurrenceEndAt}은 무시된다.
 *
 * <p>{@code shiftTypeId}는 개인 근무의 시간대를 바꾼다(D → N, 개인 근무 서버 설계 Q4). 근무 종류의 시간대여야 하고, 바꾸면 약칭·이름·색을
 * 새 시간대에서 다시 복사하고 시각도 새 시간대로 채운다({@code UpdateSchedule}). 소유자의 수정만 싣는다 — 함께하는 사람의 몫과 모임 일정
 * 몫으로 가르는 길은 이 칸을 버린다.
 */
public record ScheduleUpdate(
        String title,
        String description,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        Boolean allDay,
        String timezone,
        String location,
        String color,
        java.util.UUID categoryId,
        boolean clearCategory,
        List<Integer> reminderMinutesBeforeList,
        ScheduleRecurrence recurrence,
        List<Integer> recurrenceWeekdays,
        Integer anniversarySinceYear,
        List<Integer> milestoneDays,
        OffsetDateTime recurrenceEndAt,
        boolean clearRecurrenceEndAt,
        ExternalCalendarLink externalCalendar,
        boolean clearExternalCalendar,
        java.util.UUID shiftTypeId,
        LunarEdit lunar) {

    public ScheduleUpdate {
        color = ScheduleColor.validated(color);
        lunar = lunar == null ? LunarEdit.KEEP : lunar;
    }

    /** 음력을 말하지 않는 수정 — 음력은 그대로 두고, 시작 날을 옮기면 새 날의 음력 날을 따른다({@code Schedule#applying}). */
    public ScheduleUpdate(
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String timezone,
            String location,
            String color,
            java.util.UUID categoryId,
            boolean clearCategory,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays,
            OffsetDateTime recurrenceEndAt,
            boolean clearRecurrenceEndAt,
            ExternalCalendarLink externalCalendar,
            boolean clearExternalCalendar,
            java.util.UUID shiftTypeId) {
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
                clearCategory,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                recurrenceEndAt,
                clearRecurrenceEndAt,
                externalCalendar,
                clearExternalCalendar,
                shiftTypeId,
                LunarEdit.KEEP);
    }

    /** 근무 시간대를 건드리지 않는 수정 — 개인 근무가 생기기 전의 모든 길. */
    public ScheduleUpdate(
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String timezone,
            String location,
            String color,
            java.util.UUID categoryId,
            boolean clearCategory,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays,
            OffsetDateTime recurrenceEndAt,
            boolean clearRecurrenceEndAt,
            ExternalCalendarLink externalCalendar,
            boolean clearExternalCalendar) {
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
                clearCategory,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                recurrenceEndAt,
                clearRecurrenceEndAt,
                externalCalendar,
                clearExternalCalendar,
                null);
    }

    /** 기념일의 두 칸을 건드리지 않는 수정. 기념일이 아닌 일정은 그 칸을 쓸 일이 없다. */
    public ScheduleUpdate(
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String timezone,
            String location,
            String color,
            java.util.UUID categoryId,
            boolean clearCategory,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            List<Integer> recurrenceWeekdays,
            OffsetDateTime recurrenceEndAt,
            boolean clearRecurrenceEndAt,
            ExternalCalendarLink externalCalendar,
            boolean clearExternalCalendar) {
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
                clearCategory,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceWeekdays,
                null,
                null,
                recurrenceEndAt,
                clearRecurrenceEndAt,
                externalCalendar,
                clearExternalCalendar);
    }

    /** 외부 캘린더와의 짝을 건드리지 않는 수정. */
    public ScheduleUpdate(
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String timezone,
            String location,
            String color,
            java.util.UUID categoryId,
            boolean clearCategory,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt,
            boolean clearRecurrenceEndAt) {
        // 요일을 말하지 않는 옛 수정 요청. null이 "그대로 두기"다.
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
                clearCategory,
                reminderMinutesBeforeList,
                recurrence,
                null,
                null,
                null,
                recurrenceEndAt,
                clearRecurrenceEndAt,
                null,
                false);
    }

    /** 카테고리도 반복도 건드리지 않는 수정. */
    public ScheduleUpdate(
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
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
                false,
                reminderMinutesBeforeList,
                null,
                null,
                false);
    }

    /**
     * 모임 일정에 적을 수 있는 부분 — 종류와 색을 뺀 같은 수정. 모임 일정에는 만든 사람에게도 종류가 없고 색은 모임 색이라, 보내도
     * 적지 않는다.
     */
    public ScheduleUpdate forTeamSchedule() {
        return new ScheduleUpdate(
                title,
                description,
                startAt,
                endAt,
                allDay,
                timezone,
                location,
                null,
                null,
                false,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                recurrenceEndAt,
                clearRecurrenceEndAt,
                externalCalendar,
                clearExternalCalendar,
                null,
                lunar);
    }

    /** 외부 캘린더와의 짝만 적는 수정. 동기화가 내보낸 일정에 짝을 묶음으로 적을 때 쓴다. */
    public static ScheduleUpdate externalCalendarOnly(ExternalCalendarLink externalCalendar) {
        return new ScheduleUpdate(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                externalCalendar,
                false);
    }

    /**
     * 외부 캘린더와의 짝만 바꾸는 수정인가. 읽기 전용 일정도 이것만은 받는다 — 내용이 아니라 기기
     * 캘린더와 맞춰 둔 기록이라서다. 막으면 가져온 일정을 애플 캘린더로 내보낸 동기화가 짝을 적지 못해,
     * 다음 대조마다 같은 일정을 한 벌씩 더 내보낸다.
     */
    public boolean touchesOnlyExternalCalendar() {
        return title == null
                && description == null
                && startAt == null
                && endAt == null
                && allDay == null
                && timezone == null
                && location == null
                && color == null
                && categoryId == null
                && !clearCategory
                && reminderMinutesBeforeList == null
                && recurrence == null
                && recurrenceEndAt == null
                && !clearRecurrenceEndAt
                && shiftTypeId == null
                && lunar.keeps();
    }
}
