package com.jaeychoi.omnime.domain.admin.report;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * 신고 상세 — 이 신고와 같은 대상의 신고 모음. 대상의 글은 가려서 주고 원문은 {@code original}로 따로 연다.
 *
 * @param subjectUserId 대상에 책임이 있는 사람(정지할 사람) — 사용자 신고는 그 사람, 모임은 모임장, 일정·조율은 만든 사람
 * @param subjectJoinedAt 그 사람의 가입일. 탈퇴했으면 비어 있다
 * @param subjectTeamCount 그 사람이 들어 있는 모임 수
 * @param teamId 대상이 속한 모임(숨길 모임). 공유 일정·사용자 신고는 비어 있다
 * @param reasons 같은 대상 신고의 사유별 수
 * @param reporterCount 같은 대상을 신고한 사람 수
 * @param resolution 처리한 조치 — {@code SUSPEND_USER}·{@code HIDE_TEAM}·{@code NONE}. 처리 대기면 비어 있다
 */
public record AdminReportDetail(
        UUID id,
        UUID reporterId,
        String targetType,
        UUID targetId,
        String maskedTarget,
        String reason,
        String status,
        Instant createdAt,
        UUID subjectUserId,
        Instant subjectJoinedAt,
        int subjectTeamCount,
        UUID teamId,
        long sameTargetPending,
        long sameTargetTotal,
        Map<String, Long> reasons,
        long reporterCount,
        String resolution,
        UUID resolvedBy,
        Instant resolvedAt) {

    public AdminReportDetail {
        reasons = Map.copyOf(reasons);
    }
}
