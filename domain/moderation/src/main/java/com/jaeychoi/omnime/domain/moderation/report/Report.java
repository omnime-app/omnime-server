package com.jaeychoi.omnime.domain.moderation.report;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 신고 한 건.
 *
 * @param subjectUserId 대상에 책임이 있는 사람 — 사용자 신고는 그 사람, 모임은 모임장, 일정·조율은 만든 사람
 * @param teamId 대상이 속한 모임. 공유 일정·사용자 신고는 비어 있다
 */
public record Report(
        UUID id,
        UUID reporterId,
        ReportTargetType targetType,
        UUID targetId,
        UUID subjectUserId,
        UUID teamId,
        ReportReason reason,
        ReportStatus status,
        Instant createdAt) {

    public static Report submitted(
            UUID reporterId,
            ReportTargetType type,
            UUID targetId,
            ReportedTarget target,
            ReportReason reason,
            Instant now) {
        return new Report(
                UuidV7.generate(),
                reporterId,
                type,
                targetId,
                target.subjectUserId(),
                target.teamId(),
                reason,
                ReportStatus.PENDING,
                now);
    }
}
