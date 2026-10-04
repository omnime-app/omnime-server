package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 사람의 기다리는 참여 신청이 없다(404) — 신청하지 않았거나, 취소했거나, 이미 정했거나, 그사이 모임을 나갔다. */
public class TeamApplicationNotFoundException extends DomainException {

    public TeamApplicationNotFoundException(UUID scheduleId, UUID applicantId) {
        super("no pending application by " + applicantId + " to schedule " + scheduleId);
    }
}
