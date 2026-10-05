package com.jaeychoi.omnime.domain.team.view;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.schedule.TeamScheduleGlance;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

import lombok.RequiredArgsConstructor;

/**
 * 내 모임 목록과 내가 남긴 가입 신청, 그리고 내 모임 수와 한도. 삭제 대기 중인 모임은 모임장에게만 보인다. 모임마다의 다음 일정·기다리는 참여
 * 신청은 모임 수와 상관없이 한 번에 묻는다({@link TeamSchedules#summariesFor}).
 */
@RequiredArgsConstructor
public class ListMyTeams {

    private final Teams teams;
    private final TeamAllowances allowances;
    private final TeamSchedules schedules;

    public MyTeams list(UUID userId) {
        List<TeamState> visible = teams.teamsOf(userId).stream()
                .filter(state -> visibleRole(state, userId).isPresent())
                .toList();
        Set<UUID> teamIds = visible.stream().map(state -> state.team().id()).collect(Collectors.toSet());
        Map<UUID, TeamScheduleGlance> glances = teamIds.isEmpty() ? Map.of() : schedules.summariesFor(userId, teamIds);
        List<TeamDetail> mine = visible.stream()
                .map(state -> GetTeam.detailOf(
                        state,
                        visibleRole(state, userId).orElseThrow(),
                        allowances,
                        glances.getOrDefault(state.team().id(), TeamScheduleGlance.none())))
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
