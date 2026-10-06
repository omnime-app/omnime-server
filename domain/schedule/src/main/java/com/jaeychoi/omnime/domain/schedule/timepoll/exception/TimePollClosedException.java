package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 모으는 중(OPEN)이 아닌 투표에 답하거나 마감·마감 시각·다시 알리기를 하려 했다, 또는 이미 끝난(그만둠·닫힘) 투표를 정하거나 그만두려
 * 했다(409). 마감 뒤에는 답이 고정이다.
 */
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
