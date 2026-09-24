package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 되돌리기 기한이 지났다. 사본은 남아 있지만 약속한 기한 밖이다. */
public class ScheduleProposalUndoExpiredException extends DomainException {

    public ScheduleProposalUndoExpiredException(UUID proposalId, Instant undoableUntil) {
        super("Schedule proposal " + proposalId + " could be undone until " + undoableUntil);
    }
}
