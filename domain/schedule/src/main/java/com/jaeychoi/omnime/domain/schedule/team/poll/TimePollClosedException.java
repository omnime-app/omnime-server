package com.jaeychoi.omnime.domain.schedule.team.poll;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 모으는 중(OPEN)이 아닌 투표에 답하려 했다(409). 마감 뒤에는 답이 고정이다. */
public class TimePollClosedException extends DomainException {

    private final TimePollStatus status;

    public TimePollClosedException(UUID pollId, TimePollStatus status) {
        super("time poll " + pollId + " is " + status);
        this.status = status;
    }

    public TimePollStatus status() {
        return status;
    }
}
