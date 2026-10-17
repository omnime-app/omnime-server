package com.jaeychoi.omnime.domain.admin.prompt;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 지시문 열쇠 하나.
 *
 * @param activeVersion 지금 쓰는 판
 * @param activatedBy 켠 운영자. 서버가 스스로 켰으면(처음 배포·읽을 수 없는 판) {@code null}
 * @param versions 올린 판, 올린 차례로
 */
public record AdminAiPrompt(
        String key, String activeVersion, Instant activatedAt, UUID activatedBy, List<AdminAiPromptVersion> versions) {}
