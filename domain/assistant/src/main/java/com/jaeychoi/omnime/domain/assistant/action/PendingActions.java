package com.jaeychoi.omnime.domain.assistant.action;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 확인 카드의 일 — 남기기, 보기, 확인, 거절. 종류는 {@link ActionHandler}를 하나 더하면 는다(메시지 보내기도 같은 틀에 들어간다).
 *
 * <p>기다리는 시간({@code ttl})이 지난 일은 없는 것과 같다. 어제 대화의 "모임 지워 줘"를 오늘 실수로 누르지 않게.
 *
 * <p>같은 종류·같은 대상({@link ActionHandler#targetOf})의 카드는 하나만 기다린다 — 새 카드가 앞 카드를 닫고("이름 ‘러닝’으로" →
 * "아니 ‘러닝크루’로"가 두 장이 되어 둘 다 누르면 두 번 바뀌던 것), 하나를 실행하면 나머지를 닫는다. 누른 카드가 다시 눌러도 될 수 없는
 * 까닭으로 막히면({@link ActionFailures}) 그 카드도 닫는다. 닫은 카드의 상태는 거절과 같다(까닭은 {@link PendingAction.Closure}).
 */
public final class PendingActions {
    private final PendingActionStore store;
    private final Map<String, ActionHandler> handlers;
    private final Clock clock;
    private final Duration ttl;
    private final ActionFailures failures;

    public PendingActions(PendingActionStore store, List<ActionHandler> handlers, Clock clock, Duration ttl) {
        this(store, handlers, clock, ttl, ActionFailures.NONE);
    }

    public PendingActions(
            PendingActionStore store,
            List<ActionHandler> handlers,
            Clock clock,
            Duration ttl,
            ActionFailures failures) {
        this.failures = failures;
        this.store = store;
        this.handlers =
                handlers.stream().collect(Collectors.toUnmodifiableMap(ActionHandler::kind, Function.identity()));
        this.clock = clock;
        this.ttl = ttl;
    }

    /** 도구가 부른다. 주인은 실행 단위의 신원이다 — 모델이 넘긴 값이 아니다. 모르는 종류는 조립 잘못이라 바로 실패한다. */
    public PendingAction offer(ToolContext context, String kind, JsonNode payload, String summary) {
        if (!handlers.containsKey(kind)) {
            throw new IllegalStateException("no handler for pending action kind: " + kind);
        }
        Instant now = clock.instant();
        PendingAction action = new PendingAction(
                UuidV7.generate(now),
                context.principal().userId(),
                context.conversationId(),
                context.requestId(),
                kind,
                payload,
                summary,
                PendingAction.Status.PENDING,
                now,
                Optional.empty(),
                Optional.empty());
        store.save(action);
        closeOthers(
                action,
                new PendingAction.Closure(
                        PendingAction.Closure.Reason.SUPERSEDED, context.requestId(), Optional.empty()));
        return action;
    }

    /** 같은 종류·같은 대상의 다른 기다리는 카드를 닫는다. 대상이 없는 종류는 닫지 않는다. */
    private void closeOthers(PendingAction kept, PendingAction.Closure closure) {
        Optional<String> target = handlers.get(kept.kind()).targetOf(kept.payload());
        if (target.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        for (PendingAction other : store.pending(kept.userId(), cutoff())) {
            if (!other.id().equals(kept.id())
                    && other.kind().equals(kept.kind())
                    && handlers.get(other.kind()).targetOf(other.payload()).equals(target)) {
                store.close(kept.userId(), other.id(), PendingAction.Status.PENDING, closure, now);
            }
        }
    }

    /** 이 요청들이 닫게 한 앞 카드 — 대화의 그 턴이 "앞 카드를 닫았어요"를 그린다. */
    public Map<UUID, List<PendingAction>> closedBy(UUID userId, Collection<UUID> requestIds) {
        if (requestIds.isEmpty()) {
            return Map.of();
        }
        return store.closedBy(userId, requestIds).stream()
                .filter(action -> action.closure()
                        .flatMap(PendingAction.Closure::byRequestId)
                        .isPresent())
                .collect(Collectors.groupingBy(action -> action.closure()
                        .flatMap(PendingAction.Closure::byRequestId)
                        .get()));
    }

    public List<PendingAction> pending(UUID userId) {
        return store.pending(userId, cutoff());
    }

    /** 대화의 턴마다 카드 — 요청 id별로. 기다리는 시간이 지난 기다림은 앱이 {@link #expiresAt}으로 접는다. */
    public Map<UUID, List<PendingAction>> ofRequests(UUID userId, Collection<UUID> requestIds) {
        if (requestIds.isEmpty()) {
            return Map.of();
        }
        return store.ofRequests(userId, requestIds).stream()
                .filter(action -> action.requestId().isPresent())
                .collect(Collectors.groupingBy(action -> action.requestId().get()));
    }

    /** 이때가 지나면 확인할 수 없다. */
    public Instant expiresAt(PendingAction action) {
        return action.createdAt().plus(ttl);
    }

    /**
     * 확인한 사람의 권한으로 실행한다. 먼저 기다림 → 실행 중으로 옮겨 두 번 실행을 막는다. 규칙에 걸리면 기다림으로 되돌리고 그 예외를
     * 그대로 던진다(다시 눌러도 될 수 없는 까닭이면 닫고 던진다) — 유스케이스는 걸리면 아무것도 쓰지 않으니 다시 눌러도 안전하고, 사람이 고쳐 채운 값(내 답)으로 다시 누르거나 거절할
     * 수 있다.
     *
     * @param input 사람이 카드에서 채운 값. 없으면 빈 객체
     *
     * @throws PendingActionNotFoundException 없음·남의 것·시간 지남
     * @throws PendingActionDecidedException 이미 정해졌다
     */
    public PendingAction confirm(UUID userId, UUID actionId, JsonNode input) {
        PendingAction action = waiting(userId, actionId);
        Instant now = clock.instant();
        if (!store.move(userId, actionId, PendingAction.Status.PENDING, PendingAction.Status.RUNNING, cutoff(), now)) {
            throw decided(userId, actionId);
        }
        ActionHandler handler = handlers.get(action.kind());
        Optional<JsonNode> result;
        try {
            result = handler.execute(userId, action.payload(), input);
        } catch (RuntimeException refused) {
            Optional<String> lasting = failures.lastingMessageOf(refused);
            if (lasting.isPresent()) {
                store.close(
                        userId,
                        actionId,
                        PendingAction.Status.RUNNING,
                        new PendingAction.Closure(
                                PendingAction.Closure.Reason.CANNOT_SUCCEED, Optional.empty(), lasting),
                        clock.instant());
            } else {
                store.finish(userId, actionId, PendingAction.Status.PENDING, Optional.empty(), clock.instant());
            }
            throw refused;
        }
        Instant done = clock.instant();
        store.finish(userId, actionId, PendingAction.Status.DONE, result, done);
        closeOthers(
                action,
                new PendingAction.Closure(
                        PendingAction.Closure.Reason.SIBLING_DONE, Optional.empty(), Optional.empty()));
        return new PendingAction(
                action.id(),
                action.userId(),
                action.conversationId(),
                action.requestId(),
                action.kind(),
                action.payload(),
                action.summary(),
                PendingAction.Status.DONE,
                action.createdAt(),
                Optional.of(done),
                result);
    }

    public void decline(UUID userId, UUID actionId) {
        waiting(userId, actionId);
        if (!store.move(
                userId,
                actionId,
                PendingAction.Status.PENDING,
                PendingAction.Status.DECLINED,
                cutoff(),
                clock.instant())) {
            throw decided(userId, actionId);
        }
    }

    /**
     * 대화에서 "그거 하지 마"로 기다리는 카드를 닫는다 — 거절과 같은 상태이고 닫은 턴을 적는다. 그사이 정해졌으면 닫지 않고 거짓이다(사람이
     * 누른 것이 아니라 409를 주지 않는다).
     */
    public boolean dismiss(UUID userId, UUID actionId, UUID requestId) {
        return store.close(
                userId,
                actionId,
                PendingAction.Status.PENDING,
                new PendingAction.Closure(
                        PendingAction.Closure.Reason.DISMISSED, Optional.of(requestId), Optional.empty()),
                clock.instant());
    }

    private PendingAction waiting(UUID userId, UUID actionId) {
        PendingAction action = store.find(userId, actionId)
                .filter(found -> !found.createdAt().isBefore(cutoff()))
                .orElseThrow(() -> new PendingActionNotFoundException(actionId));
        if (action.status() != PendingAction.Status.PENDING) {
            throw new PendingActionDecidedException(actionId, action.status());
        }
        return action;
    }

    private RuntimeException decided(UUID userId, UUID actionId) {
        PendingAction.Status now =
                store.find(userId, actionId).map(PendingAction::status).orElse(PendingAction.Status.DECLINED);
        return new PendingActionDecidedException(actionId, now);
    }

    private Instant cutoff() {
        return clock.instant().minus(ttl);
    }
}
