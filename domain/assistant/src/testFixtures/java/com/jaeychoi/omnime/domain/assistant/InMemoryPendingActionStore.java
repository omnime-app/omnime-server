package com.jaeychoi.omnime.domain.assistant;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionStore;

/** 기다리는 일 대역. 주인이 맞아야 보이고, 상태는 지금 값이 맞을 때만 바뀐다 — 운영 구현이 지킬 규칙과 같다. */
public final class InMemoryPendingActionStore implements PendingActionStore {
    private final Map<UUID, PendingAction> rows = new LinkedHashMap<>();

    @Override
    public synchronized void save(PendingAction action) {
        rows.put(action.id(), action);
    }

    @Override
    public synchronized Optional<PendingAction> find(UUID userId, UUID actionId) {
        return Optional.ofNullable(rows.get(actionId))
                .filter(action -> action.userId().equals(userId));
    }

    @Override
    public synchronized List<PendingAction> ofRequests(UUID userId, Collection<UUID> requestIds) {
        return rows.values().stream()
                .filter(action -> action.userId().equals(userId))
                .filter(action ->
                        action.requestId().filter(requestIds::contains).isPresent())
                .toList();
    }

    @Override
    public synchronized List<PendingAction> pending(UUID userId, Instant since) {
        return rows.values().stream()
                .filter(action -> action.userId().equals(userId))
                .filter(action -> action.status() == PendingAction.Status.PENDING)
                .filter(action -> !action.createdAt().isBefore(since))
                .sorted(Comparator.comparing(PendingAction::createdAt))
                .toList();
    }

    @Override
    public synchronized boolean move(
            UUID userId, UUID actionId, PendingAction.Status from, PendingAction.Status to, Instant since, Instant at) {
        Optional<PendingAction> found = find(userId, actionId)
                .filter(action -> action.status() == from)
                .filter(action -> !action.createdAt().isBefore(since));
        found.ifPresent(action -> rows.put(actionId, with(action, to, Optional.of(at), action.result())));
        return found.isPresent();
    }

    @Override
    public synchronized boolean close(
            UUID userId, UUID actionId, PendingAction.Status from, PendingAction.Closure closure, Instant at) {
        Optional<PendingAction> found = find(userId, actionId).filter(action -> action.status() == from);
        found.ifPresent(action -> rows.put(
                actionId,
                new PendingAction(
                        action.id(),
                        action.userId(),
                        action.conversationId(),
                        action.requestId(),
                        action.kind(),
                        action.payload(),
                        action.summary(),
                        PendingAction.Status.DECLINED,
                        action.createdAt(),
                        Optional.of(at),
                        action.result(),
                        Optional.of(closure),
                        action.automatic())));
        return found.isPresent();
    }

    @Override
    public synchronized List<PendingAction> closedBy(UUID userId, Collection<UUID> requestIds) {
        return rows.values().stream()
                .filter(action -> action.userId().equals(userId))
                .filter(action -> action.closure()
                        .flatMap(PendingAction.Closure::byRequestId)
                        .filter(requestIds::contains)
                        .isPresent())
                .toList();
    }

    @Override
    public synchronized boolean markUndone(UUID userId, UUID actionId, Instant at) {
        Optional<PendingAction> found = find(userId, actionId)
                .filter(action -> action.status() == PendingAction.Status.DONE)
                .filter(action -> action.automatic()
                        .filter(automatic -> automatic.undoneAt().isEmpty())
                        .isPresent());
        found.ifPresent(action -> rows.put(actionId, undone(action, Optional.of(at))));
        return found.isPresent();
    }

    @Override
    public synchronized void clearUndone(UUID userId, UUID actionId) {
        find(userId, actionId)
                .filter(PendingAction::autoApplied)
                .ifPresent(action -> rows.put(actionId, undone(action, Optional.empty())));
    }

    private static PendingAction undone(PendingAction action, Optional<Instant> at) {
        return new PendingAction(
                action.id(),
                action.userId(),
                action.conversationId(),
                action.requestId(),
                action.kind(),
                action.payload(),
                action.summary(),
                action.status(),
                action.createdAt(),
                action.decidedAt(),
                action.result(),
                action.closure(),
                action.automatic().map(automatic -> new PendingAction.Automatic(automatic.undo(), at)));
    }

    @Override
    public synchronized void finish(
            UUID userId, UUID actionId, PendingAction.Status status, Optional<JsonNode> result, Instant at) {
        find(userId, actionId)
                .filter(action -> action.status() == PendingAction.Status.RUNNING)
                .ifPresent(action -> rows.put(actionId, with(action, status, Optional.of(at), result)));
    }

    private static PendingAction with(
            PendingAction action, PendingAction.Status status, Optional<Instant> at, Optional<JsonNode> result) {
        return new PendingAction(
                action.id(),
                action.userId(),
                action.conversationId(),
                action.requestId(),
                action.kind(),
                action.payload(),
                action.summary(),
                status,
                action.createdAt(),
                at,
                result,
                action.closure(),
                action.automatic());
    }
}
