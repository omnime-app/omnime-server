package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 참여 답 카드를 받아들이는데 답(참여·불참)이 없다 — AI가 확신하지 못했고 누른 버튼도 오지 않았다(400). 제안은 대기 그대로다. */
public class InviteAnswerMissingException extends DomainException {

    public InviteAnswerMissingException(UUID proposalId) {
        super("Invite answer is missing for proposal " + proposalId);
    }
}
