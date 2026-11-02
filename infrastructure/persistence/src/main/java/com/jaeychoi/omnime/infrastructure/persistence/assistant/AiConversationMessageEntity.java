package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/** 대화의 한 줄. 본문과 도구 호출은 잠근다 — 도구 결과에 일정 제목이 들어 있다. */
@Entity
@Table(name = "ai_conversation_messages")
class AiConversationMessageEntity {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(nullable = false)
    private int seq;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AgentMessage.Role role;

    @Column(name = "agent_key", nullable = false)
    private String agentKey;

    @Column(name = "tool_call_id")
    private String toolCallId;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "content_enc", nullable = false)
    private SealedText contentEnc;

    /** 모델이 부탁한 도구 호출들의 JSON. 없으면 비어 있다. */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "tool_calls_enc")
    private SealedText toolCallsEnc;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AiConversationMessageEntity() {}

    AiConversationMessageEntity(
            UUID id,
            UUID conversationId,
            int seq,
            AgentMessage.Role role,
            String agentKey,
            String toolCallId,
            String content,
            String toolCallsJson,
            Instant createdAt) {
        this.id = id;
        this.conversationId = conversationId;
        this.seq = seq;
        this.role = role;
        this.agentKey = agentKey;
        this.toolCallId = toolCallId;
        this.contentEnc = SealedText.of(content);
        this.toolCallsEnc = SealedText.of(toolCallsJson);
        this.createdAt = createdAt;
    }

    Instant createdAt() {
        return createdAt;
    }

    AgentMessage.Role role() {
        return role;
    }

    String toolCallId() {
        return toolCallId;
    }

    String content() {
        return SealedText.textOf(contentEnc);
    }

    String toolCallsJson() {
        return SealedText.textOf(toolCallsEnc);
    }
}
