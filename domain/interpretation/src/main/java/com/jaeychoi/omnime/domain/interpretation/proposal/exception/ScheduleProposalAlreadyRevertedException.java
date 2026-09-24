package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 이미 되돌린 제안이다. 두 번 되돌리면 같은 일정이 두 벌 생긴다 — 두 기기에서 동시에 눌러도 하나만 이긴다.
 */
public class ScheduleProposalAlreadyRevertedException extends DomainException {

    public ScheduleProposalAlreadyRevertedException(UUID proposalId) {
        super("Schedule proposal " + proposalId + " is already reverted");
    }
}
