package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 이어서 불러올 수 없는 제안이다 — 취소가 아니거나, 찾은 조건을 남기기 전에 만들어졌거나, 거절·되돌린 제안이다.
 */
public class ScheduleProposalNotContinuableException extends DomainException {

    public ScheduleProposalNotContinuableException(UUID proposalId) {
        super("Schedule proposal " + proposalId + " cannot be continued");
    }
}
