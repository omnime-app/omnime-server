package com.jaeychoi.omnime.app.api.controller;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.TeamProposalDecisions;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;

import lombok.RequiredArgsConstructor;

/** 운영의 {@link ConversationRooms} — 모임 제안 화면과 같은 "진행 중인 내 모임", 사람 줄과 같은 차단 렌즈, 모임 화면과 같은 이름. */
@Component
@RequiredArgsConstructor
class TeamConversationRooms implements ConversationRooms {

    private final TeamProposalDecisions teamDecisions;
    private final BlockLenses lenses;
    private final TeamLookups teamLookups;

    @Override
    public Map<UUID, TeamCard> teamsOf(UUID userId) {
        return teamDecisions.activeTeamsOf(userId);
    }

    @Override
    public Set<UUID> hiddenFrom(UUID userId) {
        return lenses.of(userId).hidden();
    }

    @Override
    public Map<UUID, String> namesOf(Collection<UUID> userIds) {
        return teamLookups.namesOf(userIds);
    }
}
