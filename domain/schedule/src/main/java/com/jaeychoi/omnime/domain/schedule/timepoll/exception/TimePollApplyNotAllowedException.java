package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 참여를 신청할 수 없는 투표다 — 멤버 모두에게 묻는 투표이거나 신청을 받지 않는다(409). */
public class TimePollApplyNotAllowedException extends DomainException {

    public TimePollApplyNotAllowedException(UUID pollId) {
        super("time poll " + pollId + " does not take applications");
    }
}
