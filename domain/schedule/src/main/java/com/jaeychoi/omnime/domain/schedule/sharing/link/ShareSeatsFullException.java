package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 자리가 다 찼다(409). 요금제 한도(402)가 아니다 — 막힌 사람은 들어오려는 사람이고, 그 사람이 할 수 있는 일은 없다. 소유자가
 * 누군가를 빼면 자리가 돌아온다.
 */
public class ShareSeatsFullException extends DomainException {

    public ShareSeatsFullException(UUID scheduleId, int limit) {
        super("schedule " + scheduleId + " already has " + limit + " members");
    }
}
