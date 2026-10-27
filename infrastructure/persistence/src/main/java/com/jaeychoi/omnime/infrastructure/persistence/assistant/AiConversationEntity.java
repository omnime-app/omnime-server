package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentConversation;

@Entity
@Table(name = "ai_conversations")
class AiConversationEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AgentChannel channel;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "last_message_at", nullable = false)
    private Instant lastMessageAt;

    protected AiConversationEntity() {}

    AiConversationEntity(UUID id, UUID userId, AgentChannel channel, Instant at) {
        this.id = id;
        this.userId = userId;
        this.channel = channel;
        this.startedAt = at;
        this.lastMessageAt = at;
    }

    UUID userId() {
        return userId;
    }

    void touch(Instant at) {
        if (at.isAfter(lastMessageAt)) {
            lastMessageAt = at;
        }
    }

    AgentConversation toDomain() {
        return new AgentConversation(id, userId, channel, startedAt, lastMessageAt);
    }
}
