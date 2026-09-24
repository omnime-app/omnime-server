package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 이미 대상이 정해진 제안에 다른 대상을 골라 보냈다. 인박스가 두 기기에서 열려 있으면 생긴다. */
public class ScheduleProposalTargetAlreadyChosenException extends DomainException {

    public ScheduleProposalTargetAlreadyChosenException(UUID id) {
        super("Schedule proposal " + id + " already points at a schedule");
    }
}
