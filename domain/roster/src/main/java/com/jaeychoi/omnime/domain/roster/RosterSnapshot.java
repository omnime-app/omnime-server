package com.jaeychoi.omnime.domain.roster;

import java.util.List;

/** 근무표와 그 근무할 멤버·특정 날 인원·다듬기 revision의 배정을 한 번에 읽은 것. */
public record RosterSnapshot(
        Roster roster, List<RosterMember> members, List<DayDemand> dayDemands, List<RosterAssignment> assignments) {

    public RosterSnapshot {
        members = List.copyOf(members);
        dayDemands = List.copyOf(dayDemands);
        assignments = List.copyOf(assignments);
    }
}
