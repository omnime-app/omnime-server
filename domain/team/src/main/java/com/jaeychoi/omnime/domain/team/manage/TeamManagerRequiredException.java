package com.jaeychoi.omnime.domain.team.manage;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.schedule.ScheduleHandover;
import com.jaeychoi.omnime.support.common.DomainException;

/** 나가기 전에 관리자를 골라야 하는 일정이 있다(409). 고르지 않았거나 후보가 아닌 사람을 고른 일정과 그 후보를 싣는다. */
public class TeamManagerRequiredException extends DomainException {

    private final transient List<ScheduleHandover> handovers;

    public TeamManagerRequiredException(UUID teamId, List<ScheduleHandover> handovers) {
        super("leaving team " + teamId + " needs a manager for " + handovers.size() + " schedules");
        this.handovers = List.copyOf(handovers);
    }

    public List<ScheduleHandover> handovers() {
        return handovers;
    }
}
