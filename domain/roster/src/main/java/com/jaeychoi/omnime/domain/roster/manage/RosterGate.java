package com.jaeychoi.omnime.domain.roster.manage;

import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;

/**
 * 근무표에 들어가는 문 — 근무표를 찾고 그 모임의 모임장인지 본다. <b>지금은 읽기도 모임장만</b>이다: 게시 전 근무표는 모임장만 보고
 * (화면 1절), 게시 뒤 멤버가 보는 길은 게시와 함께 연다.
 */
@RequiredArgsConstructor
public class RosterGate {

    private final Rosters rosters;
    private final RosterTeams teams;

    /** @throws RosterNotFoundException 없거나 지웠다 */
    public Roster readable(UUID userId, UUID rosterId) {
        Roster roster = find(rosterId);
        teams.requireOwner(userId, roster.teamId());
        return roster;
    }

    /** 바꾸기 — 진행 중인 모임의 모임장만. 지금 모임 멤버를 함께 준다. */
    public RosterTeam writable(UUID userId, UUID rosterId) {
        Roster roster = find(rosterId);
        return teams.requireActiveOwner(userId, roster.teamId());
    }

    private Roster find(UUID rosterId) {
        return rosters.find(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
    }
}
