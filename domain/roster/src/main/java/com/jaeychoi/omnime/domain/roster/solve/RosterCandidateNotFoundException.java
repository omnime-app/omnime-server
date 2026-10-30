package com.jaeychoi.omnime.domain.roster.solve;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 근무표에 없는 대안이다(404) — 게시하며 지운 대안도 그렇다. */
public class RosterCandidateNotFoundException extends DomainException {

    public RosterCandidateNotFoundException(UUID candidateId) {
        super("roster candidate " + candidateId + " not found");
    }
}
