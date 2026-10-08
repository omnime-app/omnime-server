package com.jaeychoi.omnime.domain.admin.team;

import java.time.Instant;
import java.util.UUID;

/**
 * 운영 콘솔 모임 상세. 이름·설명은 가려서 준다.
 *
 * @param joinPolicy {@code AUTO}·{@code APPROVAL}
 * @param pendingJoinRequests 기다리는 가입 신청 수
 * @param schedulesLast30Days 최근 30일 안에 만든 모임 일정 수
 * @param timePollsDecided 일정으로 정해진 일정 조율 수
 * @param timePollsTotal 만든 일정 조율 수(다시 묻기로 갈음한 것 제외)
 * @param reportCount 이 모임(과 그 일정·조율)에 들어온 신고 수
 * @param pendingReportCount 그중 처리 대기
 * @param hiddenAt 운영자가 숨긴 때. 숨기지 않았으면 비어 있다
 */
public record AdminTeamDetail(
        UUID id,
        String maskedName,
        boolean hasDescription,
        String status,
        String joinPolicy,
        Instant endsAt,
        String endPolicy,
        UUID ownerId,
        int memberCount,
        int pendingJoinRequests,
        int schedulesLast30Days,
        int timePollsDecided,
        int timePollsTotal,
        long reportCount,
        long pendingReportCount,
        Instant hiddenAt,
        Instant createdAt) {}
