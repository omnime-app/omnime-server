package com.jaeychoi.omnime.domain.team.join;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 멤버 자리가 다 찼다(409). 요금제 한도(402)가 아니다 — 막힌 사람은 들어오려는 사람이고 그 사람이 할 수 있는 일은 없다. 자리는
 * 모임장의 요금제로 잰다. 신청 받기에서 걸리면 신청은 기다리는 채로 남는다.
 */
public class TeamFullException extends DomainException {

    public TeamFullException(UUID teamId, int limit) {
        super("team " + teamId + " already has " + limit + " members");
    }
}
