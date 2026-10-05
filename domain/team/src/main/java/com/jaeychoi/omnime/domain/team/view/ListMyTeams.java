package com.jaeychoi.omnime.domain.team.view;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamOverview;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.team.schedule.TeamScheduleGlance;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

import lombok.RequiredArgsConstructor;

/**
 * 내 모임 목록과 내가 남긴 가입 신청, 그리고 내 모임 수와 한도. 삭제 대기 중인 모임은 모임장에게만 보인다. 모임마다의 다음 일정·기다리는 참여
 * 신청은 모임 수와 상관없이 한 번에 묻는다({@link TeamSchedules#summariesFor}). 내가 남긴 가입 신청의 모임 정보도
 * 한 번에 읽는다({@link Teams#overviewsOf}). 그 모임들의 앞으로 일정 수도 한 번에 센다({@link TeamSchedules#openUpcomingCountsOf}).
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
        List<TeamJoinRequest> pending = teams.pendingRequestsBy(userId);
        Map<UUID, TeamOverview> overviews = pending.isEmpty()
                ? Map.of()
                : teams
                        .overviewsOf(
                                pending.stream().map(TeamJoinRequest::teamId).collect(Collectors.toSet()))
                        .stream()
                        .collect(Collectors.toMap(overview -> overview.team().id(), Function.identity()));
        Map<UUID, Integer> upcoming =
                overviews.isEmpty() ? Map.of() : schedules.openUpcomingCountsOf(overviews.keySet());
        List<PendingTeamJoin> requests = pending.stream()
                .filter(request -> overviews.containsKey(request.teamId()))
                .map(request -> new PendingTeamJoin(
                        request, overviews.get(request.teamId()), upcoming.getOrDefault(request.teamId(), 0)))
                .toList();
        return new MyTeams(
                mine, requests, teams.teamCountOf(userId), allowances.of(userId).maxTeams());
    }

    private static Optional<TeamRole> visibleRole(TeamState state, UUID userId) {
        return state.roleOf(userId).filter(role -> !state.team().isPendingDelete() || role == TeamRole.OWNER);
    }
}
