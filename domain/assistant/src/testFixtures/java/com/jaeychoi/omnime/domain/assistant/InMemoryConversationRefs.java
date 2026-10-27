package com.jaeychoi.omnime.domain.assistant;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

/** 참조 표 대역. 대화·주인·종류가 모두 맞아야 풀린다 — 운영 구현이 지킬 규칙과 같다. */
public final class InMemoryConversationRefs implements ConversationRefs {
    private record Key(UUID conversationId, UUID ownerId, EntityKind kind, String ref) {}

    private final Map<Key, UUID> byRef = new HashMap<>();
    private final Map<UUID, Integer> counters = new HashMap<>();

    @Override
    public synchronized String register(UUID conversationId, UUID ownerId, EntityKind kind, UUID entityId) {
        for (Map.Entry<Key, UUID> entry : byRef.entrySet()) {
            Key key = entry.getKey();
            if (entry.getValue().equals(entityId)
                    && key.conversationId().equals(conversationId)
                    && key.ownerId().equals(ownerId)
                    && key.kind().equals(kind)) {
                return key.ref();
            }
        }
        int next = counters.merge(conversationId, 1, Integer::sum);
        String ref = kind.refPrefix() + next;
        byRef.put(new Key(conversationId, ownerId, kind, ref), entityId);
        return ref;
    }

    @Override
    public synchronized Optional<UUID> resolve(UUID conversationId, UUID ownerId, EntityKind kind, String ref) {
        return Optional.ofNullable(byRef.get(new Key(conversationId, ownerId, kind, ref)));
    }
}
