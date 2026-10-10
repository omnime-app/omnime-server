package com.jaeychoi.omnime.domain.admin.withdrawal;

import java.time.Instant;
import java.util.UUID;

/**
 * 탈퇴 사유 한 줄의 상세. "기타"의 글이 여기에만 실린다 — 이 값을 만드는 조회는 감사 로그를 남긴다({@link GetWithdrawalFeedback}).
 *
 * @param userId 탈퇴한 사람. 유예가 끝나 계정이 익명화됐으면 비어 있다({@code null})
 * @param reason {@code NOT_USING}·{@code INCONVENIENT}·{@code MISSING_FEATURE}·{@code SWITCHING_APP}·{@code OTHER}
 * @param detail 사유가 OTHER이고 글을 적었을 때만 있다
 * @param daysSinceSignup 가입부터 탈퇴까지 꽉 찬 날 수
 * @param restoredAt 유예 안에 복구했으면 그 시각
 */
public record AdminWithdrawalFeedback(
        UUID id,
        UUID userId,
        String reason,
        String detail,
        int daysSinceSignup,
        Instant withdrawnAt,
        Instant restoredAt) {}
