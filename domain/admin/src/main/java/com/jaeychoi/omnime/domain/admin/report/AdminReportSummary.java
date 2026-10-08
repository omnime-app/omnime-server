package com.jaeychoi.omnime.domain.admin.report;

import java.time.Instant;
import java.util.UUID;

/**
 * 신고함의 한 줄 — 신고 한 건. 대상의 이름·제목은 가려서 준다("●●●●").
 *
 * @param targetType {@code TEAM}·{@code USER}·{@code TEAM_SCHEDULE}·{@code TIME_POLL}
 * @param maskedTarget 대상의 이름·제목·닉네임을 가린 것. 대상이 사라졌으면 비어 있다
 * @param reason {@code SPAM}·{@code HARASSMENT}·{@code SEXUAL_OR_OFFENSIVE}·{@code IMPERSONATION}·{@code OTHER}
 * @param status {@code PENDING}·{@code ACTIONED}·{@code DISMISSED}
 * @param sameTargetPending 같은 대상의 처리 대기 신고 수(이 줄 포함)
 * @param sameTargetTotal 같은 대상의 신고 수(상태 무관)
 * @param waitingSeconds 처리 대기면 접수부터 지금까지, 처리했으면 접수부터 처리까지 걸린 초
 */
public record AdminReportSummary(
        UUID id,
        Instant createdAt,
        String targetType,
        UUID targetId,
        String maskedTarget,
        String reason,
        String status,
        long sameTargetPending,
        long sameTargetTotal,
        long waitingSeconds) {}
