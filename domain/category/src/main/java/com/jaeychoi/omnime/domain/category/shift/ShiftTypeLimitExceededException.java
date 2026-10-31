package com.jaeychoi.omnime.domain.category.shift;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무 종류 하나에 근무 시간대가 너무 많다 — 400 {@code SHIFT_TYPE_LIMIT}, 상한은 {@code details[0].limit}. */
public class ShiftTypeLimitExceededException extends DomainException {

    private final int limit;

    public ShiftTypeLimitExceededException(int limit) {
        super("a shift category holds at most " + limit + " shift types");
        this.limit = limit;
    }

    public int limit() {
        return limit;
    }
}
