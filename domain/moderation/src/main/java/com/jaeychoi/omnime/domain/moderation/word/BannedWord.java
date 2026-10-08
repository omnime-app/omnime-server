package com.jaeychoi.omnime.domain.moderation.word;

import java.time.Instant;
import java.util.UUID;

/**
 * 금칙어 한 줄. {@code word}는 {@link NormalizedText}로 정리한 값이다.
 *
 * @param createdBy 넣은 운영자. 마이그레이션이 심은 기본 낱말은 비어 있다
 * @param disabledAt 운영자가 뺀 때. 빼도 줄은 남는다 — 다시 넣으면 같은 줄이 살아난다. 걸러 낼 때는 빠진 것을 보지 않는다
 */
public record BannedWord(
        UUID id, String word, BannedWordCategory category, UUID createdBy, Instant createdAt, Instant disabledAt) {

    public boolean active() {
        return disabledAt == null;
    }
}
