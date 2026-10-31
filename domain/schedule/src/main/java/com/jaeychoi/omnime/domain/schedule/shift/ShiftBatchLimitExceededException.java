package com.jaeychoi.omnime.domain.schedule.shift;

import com.jaeychoi.omnime.support.common.DomainException;

/** 한 번에 넣는 날이 상한을 넘는다 — 400 {@code SHIFT_BATCH_LIMIT}, 상한은 {@code details[0].limit}. 아무것도 만들지 않는다. */
public class ShiftBatchLimitExceededException extends DomainException {

    private final int limit;

    public ShiftBatchLimitExceededException(int limit) {
        super("at most " + limit + " shift days per request");
        this.limit = limit;
    }

    public int limit() {
        return limit;
    }
}
