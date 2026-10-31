package com.jaeychoi.omnime.domain.category.shift;

import java.time.LocalTime;
import java.util.UUID;

/**
 * 저장하려는 근무 시간대 하나 — 화면 목록의 한 줄. {@code id}가 비어 있으면 새 시간대이고, {@code night}가 비어 있으면 시각으로
 * 정한다.
 */
public record ShiftTypeDraft(
        UUID id,
        String name,
        String code,
        LocalTime start,
        LocalTime end,
        int breakMinutes,
        Boolean night,
        String color) {

    CategoryShiftType toShiftType() {
        return CategoryShiftType.of(id, name, code, start, end, breakMinutes, night, color);
    }
}
