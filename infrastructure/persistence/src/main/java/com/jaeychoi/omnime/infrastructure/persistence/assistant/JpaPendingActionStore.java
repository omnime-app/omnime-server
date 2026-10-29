package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionStore;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 확인을 기다리는 일. 모든 조회·갱신은 주인으로 거르고, 상태는 지금 값이 맞을 때만 바꾼다(두 기기에서 함께 눌러도 한 번). */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaPendingActionStore implements PendingActionStore {

    private final AiPendingActionJpaRepository actions;
    private final ObjectMapper json;

    @Override
    public void save(PendingAction action) {
        actions.save(new AiPendingActionEntity(
                action,
                write(action.payload()),
                action.result().map(this::write).orElse(null),
                action.automatic()
                        .flatMap(PendingAction.Automatic::undo)
                        .map(this::write)
                        .orElse(null)));
    }

    @Override
    public Optional<PendingAction> find(UUID userId, UUID actionId) {
        return actions.findByIdAndUserId(actionId, userId).map(this::toDomain);
    }

    @Override
    public List<PendingAction> ofRequests(UUID userId, Collection<UUID> requestIds) {
        return actions.findByUserIdAndRequestIdInOrderByCreatedAtAsc(userId, requestIds).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public List<PendingAction> pending(UUID userId, Instant since) {
        return actions
                .findByUserIdAndStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(
                        userId, PendingAction.Status.PENDING, since)
                .stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public boolean move(
            UUID userId, UUID actionId, PendingAction.Status from, PendingAction.Status to, Instant since, Instant at) {
        return actions.move(actionId, userId, from, to, since, at) == 1;
    }

    @Override
    public boolean close(
            UUID userId, UUID actionId, PendingAction.Status from, PendingAction.Closure closure, Instant at) {
        return actions.close(
                        actionId,
                        userId,
                        from,
                        closure.reason(),
                        closure.byRequestId().orElse(null),
                        closure.message().orElse(null),
                        at)
                == 1;
    }

    @Override
    public List<PendingAction> closedBy(UUID userId, Collection<UUID> requestIds) {
        return actions.findByUserIdAndClosedByRequestIdInOrderByCreatedAtAsc(userId, requestIds).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public boolean markUndone(UUID userId, UUID actionId, Instant at) {
        return actions.markUndone(actionId, userId, at) == 1;
    }

    @Override
    public void clearUndone(UUID userId, UUID actionId) {
        actions.clearUndone(actionId, userId);
    }

    @Override
    public void finish(UUID userId, UUID actionId, PendingAction.Status status, Optional<JsonNode> result, Instant at) {
        actions.finish(
                actionId,
                userId,
                status,
                result.map(node -> SealedText.of(write(node))).orElse(null),
                at);
    }

    private PendingAction toDomain(AiPendingActionEntity row) {
        return new PendingAction(
                row.id(),
                row.userId(),
                row.conversationId(),
                Optional.ofNullable(row.requestId()),
                row.kind(),
                read(row.payload()),
                row.summary(),
                row.status(),
                row.createdAt(),
                Optional.ofNullable(row.decidedAt()),
                Optional.ofNullable(row.result()).map(this::read),
                Optional.ofNullable(row.closedReason())
                        .map(reason -> new PendingAction.Closure(
                                reason,
                                Optional.ofNullable(row.closedByRequestId()),
                                Optional.ofNullable(row.closedMessage()))),
                row.autoApplied()
                        ? Optional.of(new PendingAction.Automatic(
                                Optional.ofNullable(row.undo()).map(this::read), Optional.ofNullable(row.undoneAt())))
                        : Optional.empty());
    }

    private String write(JsonNode node) {
        try {
            return json.writeValueAsString(node);
        } catch (JsonProcessingException wrong) {
            throw new IllegalStateException("pending action json", wrong);
        }
    }

    private JsonNode read(String text) {
        try {
            return json.readTree(text);
        } catch (JsonProcessingException wrong) {
            throw new IllegalStateException("pending action json", wrong);
        }
    }
}
