package com.jaeychoi.omnime.domain.schedule.overtime;

import com.jaeychoi.omnime.support.common.DomainException;

/** 연장 값이 규칙 밖이다 — 길이 1~720분, 쪽(BEFORE·AFTER) 필수, 메모 200자까지. 끝점은 400 {@code SHIFT_OVERTIME_INVALID}로 돌려준다. */
public class InvalidShiftOvertimeException extends DomainException {

    public InvalidShiftOvertimeException(String message) {
        super(message);
    }
}
