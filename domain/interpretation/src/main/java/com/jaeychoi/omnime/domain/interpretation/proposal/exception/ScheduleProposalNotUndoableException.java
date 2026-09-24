package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 되돌릴 수 없는 제안이다 — 취소가 아니거나, 아직 반영하지 않았거나, 지운 일정의 사본을 남기기 전에 반영했다.
 * 앱은 되돌리기를 보여 주지 않아야 한다.
 */
public class ScheduleProposalNotUndoableException extends DomainException {

    public ScheduleProposalNotUndoableException(UUID proposalId) {
        super("Schedule proposal " + proposalId + " has nothing to undo");
    }
}
