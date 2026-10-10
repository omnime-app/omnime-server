package com.jaeychoi.omnime.domain.admin.withdrawal;

import java.time.Instant;
import java.util.UUID;

/**
 * 탈퇴 사유 한 줄의 요약. <b>사용자가 쓴 글을 싣지 않는다</b> — 글이 있는지만 말하고, 읽는 일은 상세 하나로 모아 감사 로그에 남긴다
 * (문의 목록과 같다).
 *
 * @param userId 탈퇴한 사람. 유예가 끝나 계정이 익명화됐으면 비어 있다({@code null})
 * @param hasDetail "기타"에 글을 적었는가
 * @param restoredAt 유예 안에 복구했으면 그 시각
 */
public record WithdrawalFeedbackSummary(
        UUID id,
        UUID userId,
        String reason,
        boolean hasDetail,
        int daysSinceSignup,
        Instant withdrawnAt,
        Instant restoredAt) {}
