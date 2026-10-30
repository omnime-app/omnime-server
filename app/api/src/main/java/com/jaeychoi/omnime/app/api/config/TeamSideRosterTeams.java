package com.jaeychoi.omnime.app.api.config;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 쪽 창구 {@link RosterTeams}를 모임 저장소로 채운다. {@code domain:roster}는 모임 모듈을 모르므로 모임장 확인을
 * {@code app:api}가 한다. 모임 쪽 예외를 그대로 던진다 — 응답 코드가 모임 화면과 같아야 한다(404 {@code TEAM_NOT_FOUND} · 403
 * {@code TEAM_OWNER_ONLY} · 410 {@code TEAM_ENDED}).
 */
@RequiredArgsConstructor
final class TeamSideRosterTeams implements RosterTeams {

    private final Teams teams;

    @Override
    public RosterTeam requireOwner(UUID userId, UUID teamId) {
        TeamState state = read(teamId);
        state.requireOwner(userId);
        return teamOf(state);
    }

    /** 보이는 모임의 멤버면 누구나(삭제 대기 모임은 모임장만) — 모임 화면과 같은 404. */
    @Override
    public RosterTeam requireMember(UUID userId, UUID teamId) {
        TeamState state = read(teamId);
        state.requireVisibleTo(userId);
        return teamOf(state);
    }

    @Override
    public RosterTeam requireActiveOwner(UUID userId, UUID teamId) {
        TeamState state = read(teamId);
        state.requireOwner(userId);
        state.requireActive();
        return teamOf(state);
    }

    /** 보이는 모임의 멤버이고 모임이 진행 중이다 — 보이지 않으면 404, 끝났으면 모임장 쓰기와 같은 410. */
    @Override
    public RosterTeam requireActiveMember(UUID userId, UUID teamId) {
        TeamState state = read(teamId);
        state.requireVisibleTo(userId);
        state.requireActive();
        return teamOf(state);
    }

    @Override
    public boolean active(UUID teamId) {
        return teams.read(teamId).map(state -> state.team().isActive()).orElse(false);
    }

    @Override
    public Optional<UUID> ownerOf(UUID teamId) {
        return teams.read(teamId).map(TeamState::ownerId);
    }

    private TeamState read(UUID teamId) {
        return teams.read(teamId).orElseThrow(() -> new TeamNotFoundException(teamId));
    }

    private static RosterTeam teamOf(TeamState state) {
        return new RosterTeam(
                state.team().id(),
                state.ownerId(),
                state.members().stream().map(TeamMember::userId).collect(Collectors.toSet()));
    }
}
