package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 만든 사람만 하는 일(마감·정하기·마감 시각·다시 알리기·그만 모으기)을 물어본 다른 사람이 하려 했다(403). */
public class TimePollNotOwnerException extends DomainException {

    public TimePollNotOwnerException(UUID pollId) {
        super("only the creator can manage time poll " + pollId);
    }
}
