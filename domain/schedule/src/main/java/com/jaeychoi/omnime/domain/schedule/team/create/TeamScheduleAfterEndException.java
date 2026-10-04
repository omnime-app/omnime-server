package com.jaeychoi.omnime.domain.schedule.team.create;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 모임이 끝나는 때보다 뒤에 시작하는 모임 일정이다(409). 끝날 때 앞으로 일정이 남지 않게 막는다 — 끝나는 날 앞당기기와 같은 규칙이다. */
public class TeamScheduleAfterEndException extends DomainException {

    private final Instant teamEndsAt;

    public TeamScheduleAfterEndException(UUID teamId, Instant teamEndsAt) {
        super("team " + teamId + " ends at " + teamEndsAt + " before the schedule starts");
        this.teamEndsAt = teamEndsAt;
    }

    public Instant teamEndsAt() {
        return teamEndsAt;
    }
}
