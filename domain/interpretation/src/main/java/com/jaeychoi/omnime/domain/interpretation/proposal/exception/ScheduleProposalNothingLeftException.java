package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * "전부" 취소의 남은 것을 이어서 불러오려 했는데 남은 것이 없다 — 잘리지 않았거나, 그 사이 사용자가 지웠거나,
 * 이미 다른 제안이 모두 가리키고 있다. 앱은 이어서 불러오기 버튼을 거둔다.
 */
public class ScheduleProposalNothingLeftException extends DomainException {

    public ScheduleProposalNothingLeftException(UUID proposalId) {
        super("Nothing is left to continue schedule proposal " + proposalId + " with");
    }
}
