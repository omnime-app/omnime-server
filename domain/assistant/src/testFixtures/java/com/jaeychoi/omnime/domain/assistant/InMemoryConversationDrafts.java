package com.jaeychoi.omnime.domain.assistant;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationDrafts;

/** 대화 초안 대역. 수명은 시계로 센다 — 운영 구현(Redis TTL)과 같이 마지막으로 쓴 때부터다. */
public final class InMemoryConversationDrafts implements ConversationDrafts {
    private record Key(UUID conversationId, String kind) {}

    private record Entry(JsonNode draft, Instant expiresAt) {}

    private final Map<Key, Entry> drafts = new HashMap<>();
    private final Clock clock;

    public InMemoryConversationDrafts(Clock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized Optional<JsonNode> find(UUID conversationId, String kind) {
        Entry entry = drafts.get(new Key(conversationId, kind));
        if (entry == null || !clock.instant().isBefore(entry.expiresAt())) {
            return Optional.empty();
        }
        return Optional.of(entry.draft().deepCopy());
    }

    @Override
    public synchronized void save(UUID conversationId, String kind, JsonNode draft, Duration ttl) {
        drafts.put(
                new Key(conversationId, kind),
                new Entry(draft.deepCopy(), clock.instant().plus(ttl)));
    }

    @Override
    public synchronized void delete(UUID conversationId, String kind) {
        drafts.remove(new Key(conversationId, kind));
    }
}
