package com.jaeychoi.omnime.domain.roster;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 모임 창구 대역 — 모임마다 모임장과 멤버를 정해 둔다. 모임장이 아니면 {@link NotOwner}를 던진다(실제로는 모임 쪽 예외). */
public class FixedRosterTeams implements RosterTeams {

    private final Map<UUID, UUID> owners = new HashMap<>();
    private final Map<UUID, Set<UUID>> members = new HashMap<>();

    public FixedRosterTeams team(UUID teamId, UUID ownerId, Set<UUID> memberIds) {
        owners.put(teamId, ownerId);
        members.put(teamId, memberIds);
        return this;
    }

    @Override
    public RosterTeam requireOwner(UUID userId, UUID teamId) {
        if (!userId.equals(owners.get(teamId))) {
            throw new NotOwner();
        }
        return new RosterTeam(teamId, members.get(teamId));
    }

    @Override
    public RosterTeam requireActiveOwner(UUID userId, UUID teamId) {
        return requireOwner(userId, teamId);
    }

    public static class NotOwner extends DomainException {

        public NotOwner() {
            super("not the owner");
        }
    }
}
