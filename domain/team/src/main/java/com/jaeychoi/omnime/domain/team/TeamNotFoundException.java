package com.jaeychoi.omnime.domain.team;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 그런 모임이 없다(404). 멤버이 아닌 사람, 삭제 대기 중인 모임의 멤버(모임장이 아닌 사람)에게도 이것이다 — 있는지도 알려 주지
 * 않는다.
 */
public class TeamNotFoundException extends DomainException {

    public TeamNotFoundException(UUID teamId) {
        super("team not found: " + teamId);
    }
}
