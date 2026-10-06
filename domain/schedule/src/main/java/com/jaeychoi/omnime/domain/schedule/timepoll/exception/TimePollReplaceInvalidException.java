package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 다시 물으며 갈음하려는 옛 투표가 맞지 않는다(409) — 없거나, 다른 모임 것이거나, 내가 만든 것이 아니거나, 이미 정했거나 그만뒀거나
 * 닫혔다. 남의 투표가 있는지 드러내지 않도록 까닭을 가르지 않는다.
 */
public class TimePollReplaceInvalidException extends DomainException {

    public TimePollReplaceInvalidException(UUID pollId) {
        super("time poll " + pollId + " cannot be replaced");
    }
}
