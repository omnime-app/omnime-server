package com.jaeychoi.omnime.domain.schedule.shift;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import com.jaeychoi.omnime.support.common.ShiftClock;

/**
 * 그날의 근무 시각을 순간으로 — 벽시계 시각을 일정의 시간대로 바꾼다. 서버는 시간대를 짐작하지 않는다(앱이 보낸 시간대). 끝이
 * 시작보다 이르면 다음 날이다({@link ShiftClock}). 서머타임으로 없는 시각이면 그 시간대 규칙대로 뒤로 민다({@link ZonedDateTime#of}).
 */
public record ShiftSpan(OffsetDateTime start, OffsetDateTime end) {

    public static ShiftSpan of(LocalDate date, LocalTime start, LocalTime end, ZoneId zone) {
        return new ShiftSpan(
                ZonedDateTime.of(ShiftClock.startOn(date, start), zone).toOffsetDateTime(),
                ZonedDateTime.of(ShiftClock.endOn(date, start, end), zone).toOffsetDateTime());
    }
}
