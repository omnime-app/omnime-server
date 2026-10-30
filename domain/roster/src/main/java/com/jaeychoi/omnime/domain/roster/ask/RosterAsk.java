package com.jaeychoi.omnime.domain.roster.ask;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 물어보기 한 번(화면 5절 "추가할 수 없어요 · 물어보기") — 모임장이 "안 돼요"를 낸 사람 등에게 그 칸을 맡아 줄 수 있는지 묻는다. 수락하면 그
 * 칸이 다듬기에 들어간다.
 *
 * @param positionId 포지션 없는 근무 규칙이면 비어 있다
 * @param respondedAt 답했거나 닫힌 때
 */
public record RosterAsk(
        UUID id,
        UUID rosterId,
        UUID userId,
        LocalDate date,
        String shiftId,
        String positionId,
        AskStatus status,
        UUID askedBy,
        Instant createdAt,
        Instant respondedAt) {

    public static RosterAsk create(
            UUID rosterId, UUID userId, LocalDate date, String shiftId, String positionId, UUID askedBy, Instant now) {
        return new RosterAsk(
                UuidV7.generate(), rosterId, userId, date, shiftId, positionId, AskStatus.PENDING, askedBy, now, null);
    }

    public boolean pending() {
        return status == AskStatus.PENDING;
    }

    public RosterAsk answered(AskStatus next, Instant now) {
        return new RosterAsk(id, rosterId, userId, date, shiftId, positionId, next, askedBy, createdAt, now);
    }
}
