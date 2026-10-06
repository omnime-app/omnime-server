package com.jaeychoi.omnime.domain.team;

import java.time.Instant;
import java.util.UUID;

/**
 * 모임의 멤버 한 사람. 모임장도 여기 있다.
 *
 * @param joinedGeneration 어느 회차 초대로 들어왔나. 직접 만든 모임장은 비어 있다
 */
public record TeamMember(UUID teamId, UUID userId, TeamRole role, Instant joinedAt, Integer joinedGeneration) {

    /** 모임을 만든 사람. */
    public static TeamMember owner(UUID teamId, UUID userId, Instant now) {
        return new TeamMember(teamId, userId, TeamRole.OWNER, now, null);
    }

    /** 초대(바로 들어오기·신청 받기)로 들어온 사람. */
    public static TeamMember joined(UUID teamId, UUID userId, int generation, Instant now) {
        return new TeamMember(teamId, userId, TeamRole.MEMBER, now, generation);
    }
}
