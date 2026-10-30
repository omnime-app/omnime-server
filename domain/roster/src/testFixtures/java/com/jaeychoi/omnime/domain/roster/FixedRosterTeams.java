package com.jaeychoi.omnime.domain.roster;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 모임 창구 대역 — 모임마다 모임장과 멤버를 정해 둔다. 모임장이 아니면 {@link NotOwner}, 모임 멤버가 아니면 {@link NotMember}를
 * 던진다(실제로는 모임 쪽 예외).
 */
public class FixedRosterTeams implements RosterTeams {

    private final Map<UUID, UUID> owners = new HashMap<>();
    private final Map<UUID, Set<UUID>> members = new HashMap<>();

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
        return requireOwner(userId, teamId);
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

    public static class NotMember extends DomainException {

        public NotMember() {
            super("not a team member");
        }
    }
}
