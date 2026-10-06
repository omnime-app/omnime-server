package com.jaeychoi.omnime.domain.team.manage;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 끝나는 날이 앞으로 일정보다 앞이다(409). 끝날 때 앞으로 일정이 남지 않게 막는다. */
public class TeamEndsBeforeSchedulesException extends DomainException {

    private final Instant latestScheduleEnd;

    public TeamEndsBeforeSchedulesException(UUID teamId, Instant latestScheduleEnd) {
        super("team " + teamId + " has schedules until " + latestScheduleEnd);
        this.latestScheduleEnd = latestScheduleEnd;
    }

    public Instant latestScheduleEnd() {
        return latestScheduleEnd;
    }
}
