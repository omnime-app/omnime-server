package com.jaeychoi.omnime.domain.admin.word;

import java.time.Instant;
import java.util.UUID;

/**
 * 운영 콘솔이 보는 금칙어 한 줄.
 *
 * @param word 정리한 낱말(띄어쓰기·문장부호를 뺀 소문자) — 걸러 낼 때 견주는 모양 그대로다
 * @param category {@code PROFANITY}·{@code SEXUAL}·{@code HATE}·{@code SPAM}·{@code OTHER}
 * @param createdBy 넣은 운영자. 기본 낱말(마이그레이션이 심음)은 비어 있다
 */
public record AdminBannedWord(UUID id, String word, String category, UUID createdBy, Instant createdAt) {}
