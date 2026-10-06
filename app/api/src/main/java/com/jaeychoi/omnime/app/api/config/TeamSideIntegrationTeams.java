package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.jaeychoi.omnime.domain.integration.team.IntegrationTeam;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeamStatus;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/**
 * 연동 쪽 창구 {@link IntegrationTeams}를 모임 저장소로 채운다. {@code domain:integration}은 모임 모듈을 모르므로 모임장 확인과 잠금을
 * {@code app:api}가 한다. 모임장이 아니거나 보이지 않거나 끝난 모임이면 모임 쪽 예외를 그대로 던진다 — 응답 코드가 모임 화면과
 * 같아야 한다(404 {@code TEAM_NOT_FOUND} · 403 {@code TEAM_OWNER_ONLY} · 410 {@code TEAM_ENDED}).
 *
 * <p>붙이기의 잠금은 모임 저장소의 것을 그대로 쓴다 — 사용자 잠금({@code team-user:})을 먼저, 모임 행을 그다음. 모임장 넘기기·종료가
 * 같은 모임 행 잠금을 잡으므로 둘이 줄을 서고, 넘기기는 먼저 붙은 줄까지 해제한다.
 */
@RequiredArgsConstructor
final class TeamSideIntegrationTeams implements IntegrationTeams {

    private final Teams teams;

    @Override
    public <T> T asActiveOwner(UUID userId, UUID teamId, Supplier<T> work) {
        return teams.locked(teamId, List.of(userId), locked -> {
                    locked.requireOwner(userId);
                    locked.requireActive();
                    return work.get();
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }

    @Override
    public IntegrationTeam requireActiveOwner(UUID userId, UUID teamId) {
        TeamState state = read(teamId);
        state.requireOwner(userId);
        state.requireActive();
        return teamOf(state);
    }

    @Override
    public IntegrationTeam requireOwner(UUID userId, UUID teamId) {
        TeamState state = read(teamId);
        state.requireOwner(userId);
        return teamOf(state);
    }

    @Override
    public IntegrationTeam requireMember(UUID userId, UUID teamId) {
        TeamState state = read(teamId);
        state.requireVisibleTo(userId);
        return teamOf(state);
    }

    @Override
    public List<IntegrationTeam> ownedBy(UUID userId) {
        return teams.teamsOf(userId).stream()
                .filter(state -> state.roleOf(userId).orElse(null) == TeamRole.OWNER)
                .filter(state -> state.team().isActive() || state.team().isPendingDelete())
                .map(TeamSideIntegrationTeams::teamOf)
                .toList();
    }

    private TeamState read(UUID teamId) {
        return teams.read(teamId).orElseThrow(() -> new TeamNotFoundException(teamId));
    }

    private static IntegrationTeam teamOf(TeamState state) {
        return new IntegrationTeam(
                state.team().id(),
                state.team().name(),
                state.team().color(),
                IntegrationTeamStatus.valueOf(state.team().status().name()),
                state.ownerId());
    }
}
