package com.jaeychoi.omnime.domain.schedule;

import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 확정된 일정. AI가 해석한 제안({@code ScheduleDraft})과는 별도 타입이다.
 *
 * <p>id는 UUIDv7이다. 값 자체가 생성 시각순으로 정렬되어 인덱스 삽입이 한쪽 끝에 모인다. 다만 그
 * 순서는 <b>생성 시각</b>이지 일정 시각이 아니므로, 목록 정렬에는 여전히 {@code startAt}을 쓴다.
 *
 * <p>반복 일정 컬럼({@code recurrenceRule}, {@code recurrenceEndAt})은 이 모듈이 아직 읽거나 쓰지 않는다.
 * 스키마에만 자리를 만들어 뒀다.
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
        List<Integer> reminderMinutesBeforeList) {

    public Schedule {
        reminderMinutesBeforeList = normalizeReminders(reminderMinutesBeforeList);
    }

    public static Schedule create(UUID userId, NewSchedule input) {
        ZoneId zoneId = parseTimezone(input.timezone());
        validateTimeRange(input.allDay(), input.startAt(), input.endAt());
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
                ScheduleSource.MANUAL,
                null,
                ScheduleOrigin.none(),
                ScheduleStatus.ACTIVE,
                input.reminderMinutesBeforeList());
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

        validateTimeRange(newAllDay, newStartAt, newEndAt);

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
                newReminders);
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
        if (!endAt.isAfter(startAt)) {
            throw new InvalidScheduleTimeRangeException();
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
