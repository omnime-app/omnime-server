package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 되돌리려는 답이 지금 내 답이 아니다 — 그사이 다시 답했다. 앞의 답으로 돌리면 나중에 낸 답을 덮으니 아무것도 쓰지 않고 던진다.
 */
public class TimePollAnswerChangedException extends DomainException {

    public TimePollAnswerChangedException(UUID pollId) {
        super("my answer to time poll " + pollId + " changed since");
    }
}
