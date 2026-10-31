package com.jaeychoi.omnime.domain.schedule.shift;

import java.time.LocalDate;
import java.util.List;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 고른 근무 시간대가 그 종류의 것이 아니다(없거나, 지웠거나, 다른 종류의 것) — 400 {@code SHIFT_TYPE_NOT_FOUND}. 걸린 날짜들을
 * {@code details}에 싣는다. 여러 날 만들기는 하나라도 걸리면 아무것도 만들지 않는다.
 */
public class ShiftTypeNotFoundException extends DomainException {

    private final List<LocalDate> dates;

    public ShiftTypeNotFoundException(List<LocalDate> dates) {
        super("Shift type is not one of this category's shift types");
        this.dates = List.copyOf(dates);
    }

    public List<LocalDate> dates() {
        return dates;
    }
}
