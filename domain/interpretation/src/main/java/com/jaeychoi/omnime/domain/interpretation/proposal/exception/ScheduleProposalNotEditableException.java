package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 고쳐서 추가할 수 없는 제안이다 — 새 일정 제안이 아니다. 변경·취소·하위 작업은 가리키는 일정이 있어 "고쳐서 새로 만들기"가 뜻이
 * 없다.
 */
public class ScheduleProposalNotEditableException extends DomainException {

    public ScheduleProposalNotEditableException(UUID proposalId) {
        super("Schedule proposal " + proposalId + " is not a new schedule and cannot be accepted with edits");
    }
}
