package com.jaeychoi.omnime.domain.team.view;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/** 내 모임 목록과 내가 남긴 가입 신청, 그리고 내 모임 수와 한도. 삭제 대기 중인 모임은 모임장에게만 보인다. */
@RequiredArgsConstructor
public class ListMyTeams {

    private final Teams teams;
    private final TeamAllowances allowances;

    public MyTeams list(UUID userId) {
        List<TeamDetail> mine = teams.teamsOf(userId).stream()
                .flatMap(state ->
                        visibleRole(state, userId).map(role -> GetTeam.detailOf(state, role, allowances)).stream())
                .toList();
        List<PendingTeamJoin> requests = teams.pendingRequestsBy(userId).stream()
                .flatMap(request ->
                        teams.read(request.teamId()).map(state -> new PendingTeamJoin(request, state.team())).stream())
                .toList();
        return new MyTeams(
                mine, requests, teams.teamCountOf(userId), allowances.of(userId).maxTeams());
    }

    private static Optional<TeamRole> visibleRole(TeamState state, UUID userId) {
        return state.roleOf(userId).filter(role -> !state.team().isPendingDelete() || role == TeamRole.OWNER);
    }
}
