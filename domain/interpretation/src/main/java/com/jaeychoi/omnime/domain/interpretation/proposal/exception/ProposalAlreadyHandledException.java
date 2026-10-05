package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 모임 제안을 다른 멤버가 먼저 처리했다(모임 일정으로 만들었거나 무시했다) — 409 {@code PROPOSAL_ALREADY_HANDLED}. 모임 제안은 한
 * 줄을 멤버 모두가 함께 보고 한 번만 처리한다. 앱은 "이미 처리된 일정이에요"를 띄우고 칸을 다시 불러 카드를 뺀다.
 */
public class ProposalAlreadyHandledException extends DomainException {

    public ProposalAlreadyHandledException(UUID id) {
        super("Team proposal was already handled: " + id);
    }
}
