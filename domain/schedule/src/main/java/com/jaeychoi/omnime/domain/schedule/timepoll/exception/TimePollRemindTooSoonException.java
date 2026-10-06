package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 다시 알리기는 하루 한 번이다(409). {@link #nextAt}부터 다시 알릴 수 있다. */
public class TimePollRemindTooSoonException extends DomainException {

    private final Instant nextAt;

    public TimePollRemindTooSoonException(UUID pollId, Instant nextAt) {
        super("time poll " + pollId + " can be reminded again at " + nextAt);
        this.nextAt = nextAt;
    }

    public Instant nextAt() {
        return nextAt;
    }
}
