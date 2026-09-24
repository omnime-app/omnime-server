package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 대상을 다시 찾을 수 없는 제안이다. 생성이라 찾을 대상이 없거나, 찾는 조건을 남기기 전에 만들어진 제안이다.
 *
 * <p>옛 제안을 원문으로 다시 해석해 조건을 되살리지 않는다 — 그것은 AI를 부르는 일이고, 다시 찾기는 부르지
 * 않는다는 약속으로 사용 한도에서 빠진다. 그런 제안은 사용자가 직접 고르거나 다시 보낸다.
 */
public class ScheduleProposalTargetNotSearchableException extends DomainException {

    public ScheduleProposalTargetNotSearchableException(UUID id) {
        super("Schedule proposal " + id + " has no target condition to search again");
    }
}
