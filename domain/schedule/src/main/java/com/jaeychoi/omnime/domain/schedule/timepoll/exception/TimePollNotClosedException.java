package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 아직 모으는 중(OPEN)인 투표를 정하려 했다(409). 지금 마감하거나 마감을 기다린다. */
public class TimePollNotClosedException extends DomainException {

    public TimePollNotClosedException(UUID pollId) {
        super("time poll " + pollId + " is still open");
    }
}
