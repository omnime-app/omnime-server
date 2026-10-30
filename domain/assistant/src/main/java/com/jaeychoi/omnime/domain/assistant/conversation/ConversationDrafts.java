package com.jaeychoi.omnime.domain.assistant.conversation;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 대화 한 줄기에 도구가 들고 있는 초안(근무표 만들기 세션 등). 여러 턴에 걸쳐 채우는 값이라 모델의 기억에 맡기지 않고 서버가 든다 — 맡긴 에이전트는
 * 앞 대화를 받지 않으므로 초안이 곧 그 턴의 문맥이다.
 *
 * <p><b>수명이 곧 정책이다.</b> 쓸 때마다 수명을 다시 건다 — 마지막으로 고친 때부터 {@code ttl}이 지나면 없는 것과 같다. 지운 대화의 초안을 따로
 * 청소하지 않는다.
 *
 * <p>기획 2026-10-30 근무표 서버 설계 7-2절 "세션".
 */
public interface ConversationDrafts {

    /** 그 대화의 그 종류 초안. 없거나 수명이 지났으면 비어 있다. */
    Optional<JsonNode> find(UUID conversationId, String kind);

    /** 덮어쓰고 수명을 다시 건다. */
    void save(UUID conversationId, String kind, JsonNode draft, Duration ttl);

    void delete(UUID conversationId, String kind);
}
