package com.jaeychoi.omnime.domain.assistant.ref;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;

/**
 * 다른 종류의 참조를 이 종류로 읽는 길 하나 — 사람은 "카드"와 "일정"을 가르지 않는다. 넣은 새 일정 카드(p1)를 두고 "그거 지워줘"라고 하면
 * 모델이 일정 칸에 p1을 대는데, 그 카드가 만든 일정이 그 사람이 말한 것이다(2026-10-28 실기기).
 *
 * <p>관문은 이 대화에 내준 {@code from} 참조가 지금도 보일 때만 이 길을 타고, 찾은 {@code to}도 다시 "보이나"를 묻는다 — 참조를 지어낼
 * 길이 새로 생기지 않는다.
 *
 * @param from 대신 받아 줄 참조의 종류
 * @param to 도구 칸이 바라는 종류
 * @param lookup {@code from}의 id에서 {@code to}의 id로. 하나로 정해지지 않으면 비어 있다
 */
public record RefAlias(EntityKind from, EntityKind to, Lookup lookup) {
    public RefAlias {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(lookup, "lookup");
        if (from.equals(to)) {
            throw new IllegalArgumentException("an alias must join two kinds");
        }
    }

    @FunctionalInterface
    public interface Lookup {
        Optional<UUID> of(AgentPrincipal principal, UUID fromId);
    }
}
