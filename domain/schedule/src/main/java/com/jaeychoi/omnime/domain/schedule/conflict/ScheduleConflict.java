package com.jaeychoi.omnime.domain.schedule.conflict;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 겹치는 내 일정의 회차 하나.
 *
 * @param title 그 회차의 이름(이 회차만 바꾼 이름이 있으면 그것)
 * @param startAt 그 회차의 시작(옮긴 회차면 옮긴 시각)
 * @param at 확인하는 시간의 어느 회차와 겹쳤나 — 그 회차가 시작하는 날(사용자 시간대). 반복하지 않으면 그 시간의 첫날이다
 * @param overlapMinutes 겹친 분. 한쪽이 길이 없는 순간이면 0이다
 */
public record ScheduleConflict(
        UUID scheduleId,
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        LocalDate at,
        long overlapMinutes) {}
