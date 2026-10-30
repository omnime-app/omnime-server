package com.jaeychoi.omnime.domain.roster.manage;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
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

    /**
     * 근무표에 넣을 수 있는 사람 — 그 모임의 지금 멤버(모임장 포함). 모임장만 묻는다. 모임 멤버 목록은 차단 관계인 사람을 가리지만 모임장은 근무를
     * 짜야 해서 근무표 쪽은 가리지 않는다(이름은 {@code app:api}가 싣는다).
     */
    public RosterTeam people(UUID userId, UUID teamId) {
        return teams.requireOwner(userId, teamId);
    }

    /** @throws RosterNotFoundException 없거나 지웠다 */
    public RosterSnapshot get(UUID userId, UUID rosterId) {
        gate.readable(userId, rosterId);
        return rosters.snapshot(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
    }
}
