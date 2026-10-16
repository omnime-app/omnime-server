package com.jaeychoi.omnime.domain.admin.prompt;

import java.time.Instant;

/**
 * 올린 판 하나.
 *
 * @param readable 이 서버가 답 모양을 읽는가. 아니면 켤 수 없다
 * @param length 글자 수(끼우는 값을 채우기 전)
 * @param updatedAt 같은 판 이름으로 글이 바뀌었으면 그때(바뀌지 않았으면 올린 때)
 */
public record AdminAiPromptVersion(
        String version,
        int schema,
        boolean readable,
        boolean active,
        String sha256,
        int length,
        Instant registeredAt,
        Instant updatedAt) {}
