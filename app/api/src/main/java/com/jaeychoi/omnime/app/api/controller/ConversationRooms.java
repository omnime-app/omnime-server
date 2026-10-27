package com.jaeychoi.omnime.app.api.controller;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.team.TeamCard;

/**
 * AI 대화에 모임 방 턴을 싣는 데 필요한 것 — 보는 사람이 멤버인 진행 중인 모임, 차단 사이인 사람, 처리한 멤버의 이름. 모임·차단은 다른
 * 도메인이라 한 곳에서 묶는다(2026-10-28 Q1).
 */
interface ConversationRooms {

    /** 방 턴이 없는 자리(시험). */
    ConversationRooms NONE = new ConversationRooms() {
        @Override
        public Map<UUID, TeamCard> teamsOf(UUID userId) {
            return Map.of();
        }

        @Override
        public Set<UUID> hiddenFrom(UUID userId) {
            return Set.of();
        }

        @Override
        public Map<UUID, String> namesOf(Collection<UUID> userIds) {
            return Map.of();
        }
    };

    /** 보는 사람이 멤버인 진행 중인 모임. */
    Map<UUID, TeamCard> teamsOf(UUID userId);

    /** 보는 사람과 어느 쪽으로든 차단 사이인 사람. */
    Set<UUID> hiddenFrom(UUID userId);

    Map<UUID, String> namesOf(Collection<UUID> userIds);
}
