package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 제안이 내놓지 않은 일정을 대상으로 골라 보냈다.
 *
 * <p>후보는 이미 이 사용자의 일정만으로 추려져 있다. 그 밖의 id를 받아 주면 남의 일정 id를 실어 보내
 * 그 일정을 지우게 만들 수 있다.
 */
public class ScheduleProposalTargetNotOfferedException extends DomainException {

    public ScheduleProposalTargetNotOfferedException(UUID proposalId, UUID scheduleId) {
        super("Schedule " + scheduleId + " is not among the candidates of proposal " + proposalId);
    }
}
