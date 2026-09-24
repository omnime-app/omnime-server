package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

public class ScheduleProposalNotFoundException extends DomainException {

    public ScheduleProposalNotFoundException(UUID id) {
        super("Schedule proposal not found: " + id);
    }
}
