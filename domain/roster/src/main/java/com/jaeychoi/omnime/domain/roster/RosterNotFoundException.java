package com.jaeychoi.omnime.domain.roster;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 근무표가 없다(404). 지운 근무표도 이것이다. */
public class RosterNotFoundException extends DomainException {

    public RosterNotFoundException(UUID rosterId) {
        super("roster not found: " + rosterId);
    }
}
