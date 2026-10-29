package com.jaeychoi.omnime.domain.roster;

import java.util.Set;
import java.util.UUID;

/** 근무표가 모임에 묻는 것 — 모임과 지금 멤버(모임장 포함). 근무할 멤버·짝은 이 안에서만 고른다. */
public record RosterTeam(UUID id, Set<UUID> memberIds) {

    public RosterTeam {
        memberIds = Set.copyOf(memberIds);
    }
}
