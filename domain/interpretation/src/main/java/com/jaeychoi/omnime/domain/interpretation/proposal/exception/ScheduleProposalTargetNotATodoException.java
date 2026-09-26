package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 하위 작업 제안의 대상으로 '할 일'이 아닌 일정을 골랐다.
 *
 * <p>하위 작업은 할 일 성격에서만 보이므로, 그대로 넣으면 반영돼도 사용자 눈에는 사라진 것이 된다. 막고 까닭을
 * 알린다 — 앱은 그 일정의 종류를 할 일로 바꾼 뒤 다시 수락한다. 제안은 대기 그대로다.
 */
public class ScheduleProposalTargetNotATodoException extends DomainException {

    public ScheduleProposalTargetNotATodoException(UUID proposalId, UUID scheduleId) {
        super("Schedule " + scheduleId + " is not a todo, so proposal " + proposalId + " cannot put steps in it");
    }
}
