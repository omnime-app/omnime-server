package com.jaeychoi.omnime.domain.integration.team;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 연동 쪽 모임 창구의 인메모리 대역. 실제 구현은 모임 쪽 예외를 던지지만 이 모듈은 그 타입을 모르므로, 같은 세 갈래를 여기 예외로
 * 흉내 낸다 — 보이지 않음({@link NotVisible}) · 모임장 아님({@link NotOwner}) · 끝남({@link NotActive}).
 */
public final class InMemoryIntegrationTeams implements IntegrationTeams {

    public final Map<UUID, IntegrationTeam> teams = new LinkedHashMap<>();
    public final Map<UUID, Set<UUID>> members = new LinkedHashMap<>();
    /** {@link #asActiveOwner}를 몇 번 지났는지 — 잠금 안에서 붙였는지 시험이 본다. */
    public int lockedWork;

    public IntegrationTeam add(UUID teamId, UUID ownerId, IntegrationTeamStatus status) {
        IntegrationTeam team = new IntegrationTeam(teamId, "모임", "#FFAA00", status, ownerId);
        teams.put(teamId, team);
        members.computeIfAbsent(teamId, id -> new HashSet<>()).add(ownerId);
        return team;
    }

    public void join(UUID teamId, UUID userId) {
        members.computeIfAbsent(teamId, id -> new HashSet<>()).add(userId);
    }

    public void status(UUID teamId, IntegrationTeamStatus status) {
        IntegrationTeam team = teams.get(teamId);
        teams.put(teamId, new IntegrationTeam(team.id(), team.name(), team.color(), status, team.ownerId()));
    }

    public void transfer(UUID teamId, UUID newOwnerId) {
        IntegrationTeam team = teams.get(teamId);
        teams.put(teamId, new IntegrationTeam(team.id(), team.name(), team.color(), team.status(), newOwnerId));
        join(teamId, newOwnerId);
    }

    @Override
    public <T> T asActiveOwner(UUID userId, UUID teamId, Supplier<T> work) {
        requireActiveOwner(userId, teamId);
        lockedWork++;
        return work.get();
    }

    @Override
    public IntegrationTeam requireActiveOwner(UUID userId, UUID teamId) {
        IntegrationTeam team = requireOwner(userId, teamId);
        if (team.status() != IntegrationTeamStatus.ACTIVE) {
            throw new NotActive();
        }
        return team;
    }

    @Override
    public IntegrationTeam requireOwner(UUID userId, UUID teamId) {
        IntegrationTeam team = requireMember(userId, teamId);
        if (!team.ownedBy(userId)) {
            throw new NotOwner();
        }
        return team;
    }

    @Override
    public IntegrationTeam requireMember(UUID userId, UUID teamId) {
        IntegrationTeam team = teams.get(teamId);
        if (team == null || !members.getOrDefault(teamId, Set.of()).contains(userId)) {
            throw new NotVisible();
        }
        if (team.paused() && !team.ownedBy(userId)) {
            throw new NotVisible();
        }
        return team;
    }

    @Override
    public List<IntegrationTeam> ownedBy(UUID userId) {
        List<IntegrationTeam> owned = new ArrayList<>();
        teams.values().stream()
                .filter(team -> team.ownedBy(userId) && !team.ended())
                .forEach(owned::add);
        return owned;
    }

    public static final class NotVisible extends RuntimeException {}

    public static final class NotOwner extends RuntimeException {}

    public static final class NotActive extends RuntimeException {}
}
