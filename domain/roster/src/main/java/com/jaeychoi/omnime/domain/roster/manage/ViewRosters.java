package com.jaeychoi.omnime.domain.roster.manage;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;

/** 근무표 보기 — 모임의 목록과 근무표 하나 전체. 지금은 모임장만({@link RosterGate}). */
@RequiredArgsConstructor
public class ViewRosters {

    private final Rosters rosters;
    private final RosterTeams teams;
    private final RosterGate gate;

    public List<RosterSummary> list(UUID userId, UUID teamId) {
        teams.requireOwner(userId, teamId);
        return rosters.listByTeam(teamId);
    }

    /** @throws RosterNotFoundException 없거나 지웠다 */
    public RosterSnapshot get(UUID userId, UUID rosterId) {
        gate.readable(userId, rosterId);
        return rosters.snapshot(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
    }
}
