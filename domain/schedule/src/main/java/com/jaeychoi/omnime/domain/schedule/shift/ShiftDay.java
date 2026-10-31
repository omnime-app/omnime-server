package com.jaeychoi.omnime.domain.schedule.shift;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * 넣을 근무 하루. {@code start}·{@code end}가 비면 그 시간대의 시각을 쓴다 — "하루"에서 이날만 시각을 바꾸면 채워 온다(한쪽만 와도
 * 된다).
 */
public record ShiftDay(LocalDate date, UUID shiftTypeId, LocalTime start, LocalTime end) {

    public ShiftDayKey key() {
        return new ShiftDayKey(shiftTypeId, date);
    }
}
