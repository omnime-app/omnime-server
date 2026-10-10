package com.jaeychoi.omnime.domain.admin.audit;

import java.time.Instant;
import java.util.UUID;

/**
 * 운영 기록 한 줄.
 *
 * @param adminEmail 그 운영자의 이메일. 계정이 지워졌으면 비어 있다
 * @param targetType 대상의 종류({@code user}·{@code team}·{@code report}·{@code banned_word} …). 대상 없는 행동이면 비어 있다
 * @param detail 대상 id만으로 답할 수 없는 사실(정지 기한·처리한 조치와 닫은 수 …). 사용자가 쓴 글은 없다
 */
public record AdminAuditEntry(
        UUID id,
        UUID adminId,
        String adminEmail,
        String action,
        String targetType,
        UUID targetId,
        String ip,
        String detail,
        Instant createdAt) {}
