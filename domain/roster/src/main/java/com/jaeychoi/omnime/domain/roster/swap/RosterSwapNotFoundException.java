package com.jaeychoi.omnime.domain.roster.swap;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 근무 바꾸기가 없다(404) — 요청한 사람·상대·모임장이 아니면, 근무표가 지워졌으면 이것이다(있는지도 알리지 않는다). */
public class RosterSwapNotFoundException extends DomainException {

    public RosterSwapNotFoundException(UUID swapId) {
        super("roster swap not found: " + swapId);
    }
}
