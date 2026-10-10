package com.jaeychoi.omnime.domain.admin.team;

import java.time.Instant;
import java.util.UUID;

/**
 * 운영 콘솔 모임 목록의 한 줄. 이름은 가려서 준다("●●●●") — 원문은 상세의 "원문 보기"(기록됨)로만 연다.
 *
 * @param status {@code ACTIVE}·{@code ARCHIVED}·{@code PENDING_DELETE}
 * @param hidden 운영자가 숨겼다
 * @param schedulesLast30Days 최근 30일 안에 만든 모임 일정 수
 * @param reportCount 이 모임(과 그 일정·조율)에 들어온 신고 수
 */
public record AdminTeamSummary(
        UUID id,
        String maskedName,
        UUID ownerId,
        Instant createdAt,
        int memberCount,
        int schedulesLast30Days,
        long reportCount,
        String status,
        boolean hidden) {}
