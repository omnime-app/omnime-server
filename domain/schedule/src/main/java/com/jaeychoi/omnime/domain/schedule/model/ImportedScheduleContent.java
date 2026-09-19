package com.jaeychoi.omnime.domain.schedule.model;

import java.time.OffsetDateTime;

/**
 * 외부 캘린더에서 가져온 일정의 내용. 원본이 가진 것만 담는다.
 *
 * <p>카테고리·색·미리 알림이 없는 이유는 그것이 Omnime에만 있는 칸이라서다. 원본이 주지 않는 값을
 * 동기화가 지어 넣지 않는다.
 */
public record ImportedScheduleContent(
        String title,
        String description,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        String timezone,
        String location) {}
