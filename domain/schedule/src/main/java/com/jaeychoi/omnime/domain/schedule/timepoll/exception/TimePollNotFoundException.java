package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 투표가 없거나 내가 물어본 사람이 아니다(404) — 남의 투표가 있는지 드러내지 않는다. */
public class TimePollNotFoundException extends DomainException {

    public TimePollNotFoundException(UUID pollId) {
        super("time poll " + pollId + " not found");
    }
}
