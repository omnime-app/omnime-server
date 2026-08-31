package com.jaeychoi.omnime.domain.schedule.model;

import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidRecurrenceEndAtException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidReminderOffsetException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidTimezoneException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleEndAtRequiredException;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 확정된 일정. AI가 해석한 제안({@code ScheduleDraft})과는 별도 타입이다.
 *
 * <p>id는 UUIDv7이다. 값 자체가 생성 시각순으로 정렬되어 인덱스 삽입이 한쪽 끝에 모인다. 다만 그
 * 순서는 <b>생성 시각</b>이지 일정 시각이 아니므로, 목록 정렬에는 여전히 {@code startAt}을 쓴다.
 *
 * <p>{@code recurrence}는 규칙만 담는다. 개별 회차로 펼치는 일은 클라이언트가 하고, 서버는 계열을
 * 한 행으로 유지한다. {@code recurrenceEndAt}이 {@code null}이면 끝나지 않는 계열이다.
 */
public record Schedule(
        UUID id,
        UUID userId,
        String title,
        String description,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        ZoneId timezone,
        String location,
        String color,
        UUID categoryId,
        ScheduleSource source,
        UUID interpretationId,
        ScheduleOrigin origin,
        ScheduleStatus status,
        List<Integer> reminderMinutesBeforeList,
        ScheduleRecurrence recurrence,
        OffsetDateTime recurrenceEndAt) {

    public Schedule {
        reminderMinutesBeforeList = normalizeReminders(reminderMinutesBeforeList);
        recurrence = recurrence == null ? ScheduleRecurrence.NONE : recurrence;
    }

    public static Schedule create(UUID userId, NewSchedule input) {
        return create(userId, input, ScheduleSource.MANUAL, null, ScheduleOrigin.none());
    }

    /**
     * 사용자가 AI 제안을 수락해 만든 일정. 원본 해석으로 되돌아갈 수 있게 {@code interpretationId}를
     * 남기고, 메신저에서 온 것이면 어느 대화의 어느 메시지였는지를 {@code origin}이 든다.
     *
     * <p>직접 넣은 입력에서 나온 일정에는 가리킬 메시지가 없어 {@code origin}이 비어 있다.
     */
    public static Schedule createFromInterpretation(
            UUID userId, NewSchedule input, UUID interpretationId, ScheduleOrigin origin) {
        return create(userId, input, ScheduleSource.AI, interpretationId, origin);
    }

    private static Schedule create(
            UUID userId, NewSchedule input, ScheduleSource source, UUID interpretationId, ScheduleOrigin origin) {
        ZoneId zoneId = parseTimezone(input.timezone());
        validateTimeRange(input.allDay(), input.startAt(), input.endAt());
        validateRecurrenceEndAt(input.startAt(), input.recurrenceEndAt());
        return new Schedule(
                UuidV7.generate(),
                userId,
                input.title(),
                input.description(),
                input.startAt(),
                input.endAt(),
                input.allDay(),
                zoneId,
                input.location(),
                input.color(),
                input.categoryId(),
                source,
                interpretationId,
                origin == null ? ScheduleOrigin.none() : origin,
                ScheduleStatus.ACTIVE,
                input.reminderMinutesBeforeList(),
                input.recurrence(),
                input.recurrenceEndAt());
    }

    /**
     * 준 필드만 바꾼 새 일정을 만든다. {@code source}/{@code interpretationId}/{@code origin}/
     * {@code status}는 이 CRUD 범위 밖이라 바뀌지 않는다.
     *
     * <p>{@code categoryId}는 예외다. {@code null}을 "그대로 두기"로 해석하면 무카테고리로 되돌릴
     * 방법이 없으므로, {@link ScheduleUpdate#clearCategory()}로 명시적으로 비운다.
     */
    public Schedule applying(ScheduleUpdate update) {
        String newTitle = update.title() != null ? update.title() : title;
        String newDescription = update.description() != null ? update.description() : description;
        OffsetDateTime newStartAt = update.startAt() != null ? update.startAt() : startAt;
        OffsetDateTime newEndAt = update.endAt() != null ? update.endAt() : endAt;
        boolean newAllDay = update.allDay() != null ? update.allDay() : allDay;
        ZoneId newTimezone = update.timezone() != null ? parseTimezone(update.timezone()) : timezone;
        String newLocation = update.location() != null ? update.location() : location;
        String newColor = update.color() != null ? update.color() : color;
        UUID newCategoryId = resolveCategoryId(update);
        List<Integer> newReminders = update.reminderMinutesBeforeList() != null
                ? update.reminderMinutesBeforeList()
                : reminderMinutesBeforeList;
        ScheduleRecurrence newRecurrence = update.recurrence() != null ? update.recurrence() : recurrence;
        OffsetDateTime newRecurrenceEndAt =
                update.recurrenceEndAt() != null ? update.recurrenceEndAt() : recurrenceEndAt;

        validateTimeRange(newAllDay, newStartAt, newEndAt);
        validateRecurrenceEndAt(newStartAt, newRecurrenceEndAt);

        return new Schedule(
                id,
                userId,
                newTitle,
                newDescription,
                newStartAt,
                newEndAt,
                newAllDay,
                newTimezone,
                newLocation,
                newColor,
                newCategoryId,
                source,
                interpretationId,
                origin,
                status,
                newReminders,
                newRecurrence,
                newRecurrenceEndAt);
    }

    private UUID resolveCategoryId(ScheduleUpdate update) {
        if (update.clearCategory()) {
            return null;
        }
        return update.categoryId() != null ? update.categoryId() : categoryId;
    }

    private static void validateTimeRange(boolean allDay, OffsetDateTime startAt, OffsetDateTime endAt) {
        if (allDay) {
            return;
        }
        if (endAt == null) {
            throw new ScheduleEndAtRequiredException();
        }
        // 길이가 0인 일정(endAt == startAt)은 유효하다. 시각 하나를 찍어 두는 쓰임이 있다.
        if (endAt.isBefore(startAt)) {
            throw new InvalidScheduleTimeRangeException();
        }
    }

    private static void validateRecurrenceEndAt(OffsetDateTime startAt, OffsetDateTime recurrenceEndAt) {
        if (recurrenceEndAt != null && recurrenceEndAt.isBefore(startAt)) {
            throw new InvalidRecurrenceEndAtException();
        }
    }

    private static ZoneId parseTimezone(String timezone) {
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException e) {
            throw new InvalidTimezoneException(timezone, e);
        }
    }

    /** 중복 오프셋은 제거하고, 음수 오프셋은 거부한다. */
    private static List<Integer> normalizeReminders(List<Integer> reminderMinutesBeforeList) {
        for (Integer minutesBefore : reminderMinutesBeforeList) {
            if (minutesBefore == null || minutesBefore < 0) {
                throw new InvalidReminderOffsetException(minutesBefore);
            }
        }
        return reminderMinutesBeforeList.stream().distinct().toList();
    }
}
