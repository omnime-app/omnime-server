package com.jaeychoi.omnime.domain.roster.solve;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 근무표에 없는 계산이다(404). */
public class RosterSolveRunNotFoundException extends DomainException {

    public RosterSolveRunNotFoundException(UUID runId) {
        super("roster solve run " + runId + " not found");
    }
}
