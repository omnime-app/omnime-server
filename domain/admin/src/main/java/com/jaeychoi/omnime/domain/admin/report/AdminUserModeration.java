package com.jaeychoi.omnime.domain.admin.report;

/**
 * 회원 상세의 신고·차단 수.
 *
 * @param reportsReceived 이 사람에게 책임이 있는 신고(사용자 신고 + 이 사람의 모임·일정·조율 신고)
 * @param reportsPending 그중 처리 대기
 * @param reportsSubmitted 이 사람이 한 신고
 * @param blocksMade 이 사람이 차단한 사람 수
 * @param blockedBy 이 사람을 차단한 사람 수
 */
public record AdminUserModeration(
        long reportsReceived, long reportsPending, long reportsSubmitted, long blocksMade, long blockedBy) {}
