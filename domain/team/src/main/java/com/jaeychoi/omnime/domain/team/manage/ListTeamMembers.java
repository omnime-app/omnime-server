package com.jaeychoi.omnime.domain.team.manage;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/** 멤버 목록 — 모임장 먼저, 그다음 들어온 차례. 멤버이면 누구나 본다. */
@RequiredArgsConstructor
public class ListTeamMembers {

    private final Teams teams;

    /** @throws TeamNotFoundException 보이지 않는 모임이다(404) */
    public List<TeamMember> list(UUID userId, UUID teamId) {
        TeamState state = teams.read(teamId).orElseThrow(() -> new TeamNotFoundException(teamId));
        state.requireVisibleTo(userId);
        return state.members();
    }
}
