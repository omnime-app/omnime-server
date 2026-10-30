package com.jaeychoi.omnime.domain.roster.ask;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 물어보기가 없다(404) — 내게 온 것이 아니거나 근무표가 지워졌으면 이것이다. */
public class RosterAskNotFoundException extends DomainException {

    public RosterAskNotFoundException(UUID askId) {
        super("roster ask not found: " + askId);
    }
}
