package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 일정이 든 종류의 성격을 근무로 바꾸려 했다 — 400 {@code SHIFT_TYPE_CHANGE_HAS_SCHEDULES}. 그 일정들은 근무 시간대가 없어 근무가 될 수
 * 없다. 근무로 옮기려면 일정마다 편집에서 근무 종류와 시간대를 고른다.
 */
public class ShiftTypeChangeHasSchedulesException extends DomainException {

    public ShiftTypeChangeHasSchedulesException(UUID categoryId) {
        super("A category with schedules cannot become a shift category: " + categoryId);
    }
}
