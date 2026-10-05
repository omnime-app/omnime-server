package com.jaeychoi.omnime.domain.team.view;

import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.schedule.TeamScheduleGlance;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

import lombok.RequiredArgsConstructor;

/** 모임 하나를 본다. 멤버이면 누구나, 삭제 대기 중인 모임은 모임장만. */
@RequiredArgsConstructor
public class GetTeam {

    private final Teams teams;
    private final TeamAllowances allowances;
    private final TeamSchedules schedules;

    /** @throws TeamNotFoundException 보이지 않는 모임이다(404) */
    public TeamDetail get(UUID userId, UUID teamId) {
        TeamState state = teams.read(teamId).orElseThrow(() -> new TeamNotFoundException(teamId));
        TeamRole role = state.requireVisibleTo(userId);
        TeamScheduleGlance glance =
                schedules.summariesFor(userId, Set.of(teamId)).getOrDefault(teamId, TeamScheduleGlance.none());
        return detailOf(state, role, allowances, glance);
    }

    static TeamDetail detailOf(
            TeamState state, TeamRole role, TeamAllowances allowances, TeamScheduleGlance schedules) {
        UUID ownerId = state.ownerId();
        return new TeamDetail(
                state.team(),
                ownerId,
                role,
                state.memberCount(),
                allowances.of(ownerId).maxMembersPerTeam(),
                role == TeamRole.OWNER ? state.pendingRequests().size() : 0,
                schedules);
    }
}
