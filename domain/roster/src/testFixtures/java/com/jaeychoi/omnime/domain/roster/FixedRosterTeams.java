package com.jaeychoi.omnime.domain.roster;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 모임 창구 대역 — 모임마다 모임장과 멤버를 정해 둔다. 모임장이 아니면 {@link NotOwner}, 모임 멤버가 아니면 {@link NotMember}를
 * 던진다(실제로는 모임 쪽 예외). 끝난 모임의 쓰기는 {@link Ended}다.
 */
public class FixedRosterTeams implements RosterTeams {

    private final Map<UUID, UUID> owners = new HashMap<>();
    private final Map<UUID, Set<UUID>> members = new HashMap<>();
    private final Set<UUID> ended = new java.util.HashSet<>();

    public FixedRosterTeams team(UUID teamId, UUID ownerId, Set<UUID> memberIds) {
        owners.put(teamId, ownerId);
        members.put(teamId, Set.copyOf(memberIds));
        return this;
    }

    /** 모임을 떠났다. */
    public FixedRosterTeams leave(UUID teamId, UUID userId) {
        Set<UUID> left = new java.util.HashSet<>(members.get(teamId));
        left.remove(userId);
        members.put(teamId, Set.copyOf(left));
        return this;
    }

    /** 모임이 끝났다 — 보기는 그대로, 쓰기는 {@link Ended}. */
    public FixedRosterTeams end(UUID teamId) {
        ended.add(teamId);
        return this;
    }

    @Override
    public RosterTeam requireOwner(UUID userId, UUID teamId) {
        if (!userId.equals(owners.get(teamId))) {
            throw new NotOwner();
        }
        return team(teamId);
    }

    @Override
    public RosterTeam requireMember(UUID userId, UUID teamId) {
        if (!members.getOrDefault(teamId, Set.of()).contains(userId) && !userId.equals(owners.get(teamId))) {
            throw new NotMember();
        }
        return team(teamId);
    }

    @Override
    public RosterTeam requireActiveOwner(UUID userId, UUID teamId) {
        RosterTeam team = requireOwner(userId, teamId);
        requireActive(teamId);
        return team;
    }

    @Override
    public RosterTeam requireActiveMember(UUID userId, UUID teamId) {
        RosterTeam team = requireMember(userId, teamId);
        requireActive(teamId);
        return team;
    }

    @Override
    public boolean active(UUID teamId) {
        return owners.containsKey(teamId) && !ended.contains(teamId);
    }

    private void requireActive(UUID teamId) {
        if (ended.contains(teamId)) {
            throw new Ended();
        }
    }

    @Override
    public Optional<UUID> ownerOf(UUID teamId) {
        return Optional.ofNullable(owners.get(teamId));
    }

    private RosterTeam team(UUID teamId) {
        return new RosterTeam(teamId, owners.get(teamId), members.get(teamId));
    }

    public static class NotOwner extends DomainException {

        public NotOwner() {
            super("not the owner");
        }
    }

    public static class Ended extends DomainException {

        public Ended() {
            super("the team has ended");
        }
    }

    public static class NotMember extends DomainException {

        public NotMember() {
            super("not a team member");
        }
    }
}
