package com.jaeychoi.omnime.domain.schedule.shift;

import java.time.LocalDate;

import com.jaeychoi.omnime.support.common.DomainException;

/** 이날만 바꾼 시각의 시작과 끝이 같다 — 0시간인지 24시간인지 가를 수 없다. 400 {@code SHIFT_TIME_INVALID}. */
public class InvalidShiftTimeException extends DomainException {

    public InvalidShiftTimeException(LocalDate date) {
        super("a shift needs a start and a different end on " + date);
    }
}
