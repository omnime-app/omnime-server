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

import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/** 확인을 기다리는 일 한 줄. 상태 바꾸기는 저장소의 조건 갱신으로만 한다 — 이 객체를 고쳐 저장하지 않는다. */
@Entity
@Table(name = "ai_pending_actions")
class AiPendingActionEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "request_id")
    private UUID requestId;

    @Column(nullable = false)
    private String kind;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "payload_enc", nullable = false)
    private SealedText payloadEnc;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "summary_enc", nullable = false)
    private SealedText summaryEnc;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PendingAction.Status status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "result_enc")
    private SealedText resultEnc;

    @Enumerated(EnumType.STRING)
    @Column(name = "closed_reason")
    private PendingAction.Closure.Reason closedReason;

    @Column(name = "closed_by_request_id")
    private UUID closedByRequestId;

    @Column(name = "closed_message")
    private String closedMessage;

    protected AiPendingActionEntity() {}

    AiPendingActionEntity(PendingAction action, String payload) {
        this.id = action.id();
        this.userId = action.userId();
        this.conversationId = action.conversationId();
        this.requestId = action.requestId().orElse(null);
        this.kind = action.kind();
        this.payloadEnc = SealedText.of(payload);
        this.summaryEnc = SealedText.of(action.summary());
        this.status = action.status();
        this.createdAt = action.createdAt();
    }

    UUID id() {
        return id;
    }

    UUID userId() {
        return userId;
    }

    UUID conversationId() {
        return conversationId;
    }

    UUID requestId() {
        return requestId;
    }

    String kind() {
        return kind;
    }

    String payload() {
        return SealedText.textOf(payloadEnc);
    }

    String summary() {
        return SealedText.textOf(summaryEnc);
    }

    PendingAction.Status status() {
        return status;
    }

    Instant createdAt() {
        return createdAt;
    }

    Instant decidedAt() {
        return decidedAt;
    }

    PendingAction.Closure.Reason closedReason() {
        return closedReason;
    }

    UUID closedByRequestId() {
        return closedByRequestId;
    }

    String closedMessage() {
        return closedMessage;
    }

    String result() {
        return resultEnc == null ? null : SealedText.textOf(resultEnc);
    }
}
