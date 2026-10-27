package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 참조와 id의 짝. 주인은 대화 행으로 본다 — 남의 대화에 등록하거나 남의 대화에서 풀 수 없다.
 *
 * <p>번호는 대화마다 종류 앞 글자별로 1부터 센다. 한 사람의 요청은 차례로 돌기 때문에 같은 대화에 동시에 등록하는 일은 드물지만,
 * 부딪히면 기본 키가 막고 다음 번호로 다시 넣는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcConversationRefs implements ConversationRefs {

    private static final int ATTEMPTS = 5;

    private final JdbcTemplate jdbc;

    @Override
    public String register(UUID conversationId, UUID ownerId, EntityKind kind, UUID entityId) {
        if (!owns(conversationId, ownerId)) {
            throw new IllegalStateException("refs can only be registered in the owner's conversation");
        }
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            Optional<String> existing = refOf(conversationId, kind, entityId);
            if (existing.isPresent()) {
                return existing.get();
            }
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM ai_conversation_refs WHERE conversation_id = ? AND kind = ?",
                    Integer.class,
                    conversationId,
                    kind.name());
            String ref = kind.refPrefix() + (count + 1);
            int inserted = jdbc.update(
                    """
                    INSERT INTO ai_conversation_refs (conversation_id, ref, kind, entity_id)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT DO NOTHING
                    """,
                    conversationId,
                    ref,
                    kind.name(),
                    entityId);
            if (inserted == 1) {
                return ref;
            }
        }
        throw new IllegalStateException("could not register a ref after " + ATTEMPTS + " attempts");
    }

    @Override
    public Optional<UUID> resolve(UUID conversationId, UUID ownerId, EntityKind kind, String ref) {
        List<UUID> ids = jdbc.queryForList(
                """
                SELECT r.entity_id FROM ai_conversation_refs r
                JOIN ai_conversations c ON c.id = r.conversation_id
                WHERE r.conversation_id = ? AND c.user_id = ? AND r.kind = ? AND r.ref = ?
                """,
                UUID.class,
                conversationId,
                ownerId,
                kind.name(),
                ref);
        return ids.stream().findFirst();
    }

    private Optional<String> refOf(UUID conversationId, EntityKind kind, UUID entityId) {
        return jdbc
                .queryForList(
                        "SELECT ref FROM ai_conversation_refs WHERE conversation_id = ? AND kind = ? AND entity_id = ?",
                        String.class,
                        conversationId,
                        kind.name(),
                        entityId)
                .stream()
                .findFirst();
    }

    private boolean owns(UUID conversationId, UUID ownerId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_conversations WHERE id = ? AND user_id = ?",
                Integer.class,
                conversationId,
                ownerId);
        return count != null && count == 1;
    }
}
