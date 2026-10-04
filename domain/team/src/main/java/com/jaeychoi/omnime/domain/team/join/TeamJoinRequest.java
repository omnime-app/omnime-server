package com.jaeychoi.omnime.domain.team.join;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 가입 신청 하나. 한 사람이 한 모임에 기다리는 신청을 둘 둘 수 없다.
 *
 * @param inviteGeneration 어느 회차 초대로 신청했나 — 거절하면 그 회차를 막는다
 * @param decidedBy 받거나 거절한 모임장, 취소한 본인. 기다리는 동안 비어 있다
 */
public record TeamJoinRequest(
        UUID id,
        UUID teamId,
        UUID userId,
        int inviteGeneration,
        JoinRequestStatus status,
        Instant createdAt,
        Instant decidedAt,
        UUID decidedBy) {

    public static TeamJoinRequest pending(UUID teamId, UUID userId, int inviteGeneration, Instant now) {
        return new TeamJoinRequest(
                UuidV7.generate(now), teamId, userId, inviteGeneration, JoinRequestStatus.PENDING, now, null, null);
    }

    public boolean isPending() {
        return status == JoinRequestStatus.PENDING;
    }

    /** @throws TeamJoinRequestDecidedException 이미 정해졌다(409) */
    public TeamJoinRequest requirePending() {
        if (!isPending()) {
            throw new TeamJoinRequestDecidedException(id, status);
        }
        return this;
    }
}
