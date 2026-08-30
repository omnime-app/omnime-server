package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 이미 수락하거나 거절한 제안을 다시 처리하려 한 경우다. 인박스가 두 기기에서 열려 있으면 생긴다. */
public class ScheduleProposalAlreadyResolvedException extends DomainException {

    public ScheduleProposalAlreadyResolvedException(UUID id, ProposalStatus status) {
        super("Schedule proposal " + id + " is already " + status);
    }
}
