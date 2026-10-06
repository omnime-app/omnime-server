package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 모임 창구 대역. 모임을 만들고({@link #team}) 사람을 넣는다({@link #join}). */
public final class InMemoryTeamDirectory implements TeamDirectory {

    private final Map<UUID, Entry> teams = new HashMap<>();

    private static final class Entry {
        private final String name;
        private final String color;
        private TeamLifecycle status = TeamLifecycle.ACTIVE;
        private Instant endsAt;
        private final List<TeamMembership> members = new ArrayList<>();

        private Entry(String name, String color) {
            this.name = name;
            this.color = color;
        }
    }

    /** 진행 중인 모임과 그 모임장. */
    public UUID team(String name, UUID ownerId) {
        UUID teamId = UUID.randomUUID();
        teams.put(teamId, new Entry(name, "#6366F2"));
        join(teamId, ownerId, TeamMemberRole.OWNER);
        return teamId;
    }

    public void join(UUID teamId, UUID userId, TeamMemberRole role) {
        Entry entry = teams.get(teamId);
        entry.members.add(new TeamMembership(userId, role, Instant.EPOCH.plusSeconds(entry.members.size())));
    }

    public void leave(UUID teamId, UUID userId) {
        teams.get(teamId).members.removeIf(member -> member.userId().equals(userId));
    }

    public void changeStatus(UUID teamId, TeamLifecycle status) {
        teams.get(teamId).status = status;
    }

    public void endsAt(UUID teamId, Instant endsAt) {
        teams.get(teamId).endsAt = endsAt;
    }

    @Override
    public Optional<Instant> endsAtOf(UUID teamId) {
        return Optional.ofNullable(teams.get(teamId)).map(entry -> entry.endsAt);
    }

    @Override
    public Optional<TeamMemberRole> roleOf(UUID teamId, UUID userId) {
        return Optional.ofNullable(teams.get(teamId)).flatMap(entry -> entry.members.stream()
                .filter(member -> member.userId().equals(userId))
                .map(TeamMembership::role)
                .findFirst());
    }

    @Override
    public Optional<TeamLifecycle> statusOf(UUID teamId) {
        return Optional.ofNullable(teams.get(teamId)).map(entry -> entry.status);
    }

    @Override
    public List<TeamMembership> membersOf(UUID teamId) {
        return Optional.ofNullable(teams.get(teamId))
                .map(entry -> entry.members.stream()
                        .sorted(Comparator.comparing((TeamMembership member) -> member.role() != TeamMemberRole.OWNER)
                                .thenComparing(TeamMembership::joinedAt))
                        .toList())
                .orElse(List.of());
    }

    @Override
    public Map<UUID, TeamCard> cardsOf(Collection<UUID> teamIds) {
        Map<UUID, TeamCard> cards = new HashMap<>();
        teamIds.forEach(teamId -> Optional.ofNullable(teams.get(teamId))
                .ifPresent(entry -> cards.put(teamId, new TeamCard(teamId, entry.name, entry.color))));
        return cards;
    }
}
