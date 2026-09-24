package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 제안이 내놓지 않은 하위 작업을 골라 보냈다. */
public class ScheduleProposalStepNotOfferedException extends DomainException {

    public ScheduleProposalStepNotOfferedException(UUID proposalId) {
        super("A step that proposal " + proposalId + " did not offer was chosen");
    }
}
