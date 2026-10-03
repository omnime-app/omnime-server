package com.jaeychoi.omnime.domain.team;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 고치려던 사이 모임이 바뀌었다(409). 앱은 새로 읽고 다시 고친다. */
public class TeamChangedException extends DomainException {

    public TeamChangedException(UUID teamId, long expected, long actual) {
        super("team " + teamId + " is at version " + actual + ", not " + expected);
    }
}
