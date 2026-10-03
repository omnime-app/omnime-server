package com.jaeychoi.omnime.domain.team.manage;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.schedule.UpcomingTeamSchedule;
import com.jaeychoi.omnime.support.common.DomainException;

/** 앞으로 일정이 있어 모임을 삭제할 수 없다(409). 화면이 그 일정들을 보여 준다. */
public class TeamHasUpcomingSchedulesException extends DomainException {

    private final transient List<UpcomingTeamSchedule> schedules;

    public TeamHasUpcomingSchedulesException(UUID teamId, List<UpcomingTeamSchedule> schedules) {
        super("team " + teamId + " still has " + schedules.size() + " upcoming schedules");
        this.schedules = List.copyOf(schedules);
    }

    public List<UpcomingTeamSchedule> schedules() {
        return schedules;
    }
}
