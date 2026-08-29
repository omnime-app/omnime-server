package com.jaeychoi.omnime.domain.schedule;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 일정 부분 수정 요청. {@code null} 필드는 값을 그대로 둔다는 뜻이다.
 *
 * <p>{@code reminderMinutesBeforeList}는 예외적으로 준 경우 통째로 교체한다(빈 리스트를 주면
 * 알림을 전부 지운다는 뜻).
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
        List<Integer> reminderMinutesBeforeList) {}
