package com.jaeychoi.omnime.app.api.config;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/**
 * 일정 쪽 창구 {@link TeamDirectory}를 모임 저장소로 채운다. {@code domain:schedule}은 모임 모듈을 모르므로 모임의 자리·상태·이름을
 * 일정 쪽 타입으로 옮겨 담는 일을 {@code app:api}가 한다. 잠그지 않고 읽는다 — 권한 판단과 응답 그리기에만 쓴다.
 */
@RequiredArgsConstructor
final class StoredTeamDirectory implements TeamDirectory {

    private final Teams teams;

    @Override
    public Optional<TeamMemberRole> roleOf(UUID teamId, UUID userId) {
        return teams.read(teamId)
                .flatMap(state -> state.roleOf(userId))
                .map(role -> TeamMemberRole.valueOf(role.name()));
    }

    @Override
    public Optional<TeamLifecycle> statusOf(UUID teamId) {
        return teams.read(teamId)
                .map(state -> TeamLifecycle.valueOf(state.team().status().name()));
    }

    @Override
    public Optional<Instant> endsAtOf(UUID teamId) {
        return teams.read(teamId).map(state -> state.team().endsAt());
    }

    @Override
    public List<TeamMembership> membersOf(UUID teamId) {
        return teams.read(teamId).map(TeamState::members).orElse(List.of()).stream()
                .map(member -> new TeamMembership(
                        member.userId(), TeamMemberRole.valueOf(member.role().name()), member.joinedAt()))
                .toList();
    }

    @Override
    public Map<UUID, TeamCard> cardsOf(Collection<UUID> teamIds) {
        Map<UUID, TeamCard> cards = new HashMap<>();
        for (UUID teamId : teamIds) {
            teams.read(teamId)
                    .ifPresent(state -> cards.put(
                            teamId,
                            new TeamCard(
                                    teamId, state.team().name(), state.team().color())));
        }
        return cards;
    }
}
