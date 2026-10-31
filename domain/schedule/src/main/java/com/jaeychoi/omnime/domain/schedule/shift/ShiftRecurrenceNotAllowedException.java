package com.jaeychoi.omnime.domain.schedule.shift;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무 종류의 일정에 반복을 붙였다 — 400 {@code SHIFT_NO_RECURRENCE}. 근무는 날마다 일정 하나다. */
public class ShiftRecurrenceNotAllowedException extends DomainException {

    public ShiftRecurrenceNotAllowedException(UUID categoryId) {
        super("Shift category schedules cannot repeat: " + categoryId);
    }
}
