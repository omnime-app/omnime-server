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
 * 확인 카드의 일 — 남기기, 보기, 확인, 거절, 앱 화면에서 한 것으로 닫기. 종류는 {@link ActionHandler}를 하나 더하면 는다(메시지 보내기도 같은 틀에 들어간다).
 *
 * <p>기다리는 시간({@code ttl})이 지난 일은 없는 것과 같다. 어제 대화의 "모임 지워 줘"를 오늘 실수로 누르지 않게.
 *
 * <p>같은 종류·같은 대상({@link ActionHandler#targetOf})의 카드는 하나만 기다린다 — 새 카드가 앞 카드를 닫고("이름 ‘러닝’으로" →
 * "아니 ‘러닝크루’로"가 두 장이 되어 둘 다 누르면 두 번 바뀌던 것), 하나를 실행하면 나머지를 닫는다. 누른 카드가 다시 눌러도 될 수 없는
 * 까닭으로 막히면({@link ActionFailures}) 그 카드도 닫는다. 닫은 카드의 상태는 거절과 같다(까닭은 {@link PendingAction.Closure}).
 *
 * <p><b>실행기가 없는 종류의 카드</b>(Omni가 더는 하지 않는 일, 2026-11-06)는 없는 카드와 같다 — 누르기·거절·앱에서 한 것으로 닫기는
 * {@link PendingActionNotFoundException}이고, 바로 한 일이었어도 되돌릴 수 없다. 배포 때 마이그레이션이 기다리던 그런 카드를 닫는다.
 *
 * <p>자동 모드에서 확신이 하한을 넘은 일은 카드를 기다리지 않고 바로 한다({@link #apply}, 2026-10-29). 가르는 것은 부른 쪽이고, 여기는
 * 확인과 같은 실행기를 그 사람의 id로 부를 뿐이다. 바로 한 일은 {@code undoWindow} 안에서 되돌릴 수 있다({@link #undo}) — 실행기가
 * 재료를 준 일만.
 */
public final class PendingActions {
    private final PendingActionStore store;
    private final Map<String, ActionHandler> handlers;
    private final Clock clock;
    private final Duration ttl;
    private final ActionFailures failures;
    private final Duration undoWindow;

    public PendingActions(PendingActionStore store, List<ActionHandler> handlers, Clock clock, Duration ttl) {
        this(store, handlers, clock, ttl, ActionFailures.NONE);
    }

    public PendingActions(
            PendingActionStore store,
            List<ActionHandler> handlers,
            Clock clock,
            Duration ttl,
            ActionFailures failures) {
        this(store, handlers, clock, ttl, failures, ttl);
    }

    /** @param undoWindow 바로 한 일을 되돌릴 수 있는 시간(한 때부터) */
    public PendingActions(
            PendingActionStore store,
            List<ActionHandler> handlers,
            Clock clock,
            Duration ttl,
            ActionFailures failures,
            Duration undoWindow) {
        this.failures = failures;
        this.undoWindow = undoWindow;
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

    /**
     * 카드를 기다리지 않고 바로 한다 — 부른 쪽이 자동 모드·확신·조치별 하한으로 가른 뒤에 부른다. 실행은 확인과 같은 실행기를 그 사람의
     * id로 부르고(권한·한도는 그때 다시 본다), 그 직전에 되돌릴 재료를 받아 둔다. 같은 대상의 기다리는 카드는 실행한 카드처럼 닫는다.
     *
     * <p><b>실행이 걸리면 기다리는 카드를 남긴다</b> — 아무것도 쓰지 않은 채 걸렸으니 사람이 보고 누르거나 거절한다. 다시 눌러도 안 될
     * 까닭이면 누를 때 그 까닭으로 닫힌다.
     *
     * @param summary 기다리는 카드의 한 줄("‘치과’를 완료로 체크해요") — 걸려 카드로 남을 때 쓴다
     * @param doneSummary 바로 한 카드의 한 줄, 한 일을 지난 일로("‘치과’를 완료로 체크했어요")
     * @return 바로 했으면 {@code DONE}이고 {@link PendingAction#automatic()}이 찬 카드, 걸렸으면 기다리는 카드
     */
    public PendingAction apply(ToolContext context, String kind, JsonNode payload, String summary, String doneSummary) {
        ActionHandler handler = handlers.get(kind);
        if (handler == null) {
            throw new IllegalStateException("no handler for pending action kind: " + kind);
        }
        UUID userId = context.principal().userId();
        Optional<JsonNode> undo;
        Optional<JsonNode> result;
        try {
            undo = handler.undoOf(userId, payload);
            result = handler.executeNow(userId, payload);
        } catch (RuntimeException refused) {
            return offer(context, kind, payload, summary);
        }
        Instant now = clock.instant();
        PendingAction action = new PendingAction(
                UuidV7.generate(now),
                userId,
                context.conversationId(),
                context.requestId(),
                kind,
                payload,
                doneSummary,
                PendingAction.Status.DONE,
                now,
                Optional.of(now),
                result,
                Optional.empty(),
                Optional.of(new PendingAction.Automatic(undo, Optional.empty())));
        store.save(action);
        closeOthers(
                action,
                new PendingAction.Closure(
                        PendingAction.Closure.Reason.SIBLING_DONE, Optional.empty(), Optional.empty()));
        return action;
    }

    /**
     * 바로 한 일을 되돌린다 — 그 사람의 것이고, 바로 한 일이고, 실행기가 재료를 주었고, 기한 안이고, 아직 되돌리지 않았을 때만. 먼저 되돌린
     * 것으로 적어 두 번 되돌리기를 막고, 되돌리기가 규칙에 걸리면 지우고 그 예외를 그대로 던진다.
     *
     * @throws PendingActionNotFoundException 없음·남의 것
     * @throws PendingActionNotUndoableException 사람이 눌러 실행한 카드이거나 되돌리는 길이 없는 일
     * @throws PendingActionUndoExpiredException 기한이 지났다
     * @throws PendingActionAlreadyUndoneException 이미 되돌렸다
     */
    public PendingAction undo(UUID userId, UUID actionId) {
        PendingAction action =
                store.find(userId, actionId).orElseThrow(() -> new PendingActionNotFoundException(actionId));
        PendingAction.Automatic automatic = action.automatic()
                .filter(found -> handlers.containsKey(action.kind()))
                .orElseThrow(() -> new PendingActionNotUndoableException(actionId));
        if (automatic.undoneAt().isPresent()) {
            throw new PendingActionAlreadyUndoneException(actionId);
        }
        Instant until = undoableUntil(action).orElseThrow(() -> new PendingActionNotUndoableException(actionId));
        Instant now = clock.instant();
        if (!now.isBefore(until)) {
            throw new PendingActionUndoExpiredException(actionId, until);
        }
        if (!store.markUndone(userId, actionId, now)) {
            throw new PendingActionAlreadyUndoneException(actionId);
        }
        try {
            handlers.get(action.kind())
                    .undo(userId, action.payload(), automatic.undo().orElseThrow(), action.result());
        } catch (RuntimeException refused) {
            store.clearUndone(userId, actionId);
            throw refused;
        }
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
                Optional.of(new PendingAction.Automatic(automatic.undo(), Optional.of(now))));
    }

    /**
     * 바로 한 일을 이때까지 되돌릴 수 있다. 바로 한 일이 아니거나, 되돌리는 길이 없거나, 이미 되돌렸으면 비어 있다 — 앱은 이 값이 있을
     * 때만 [되돌리기]를 그린다(기한이 지났는지는 앱이 이 때로 본다).
     */
    public Optional<Instant> undoableUntil(PendingAction action) {
        return action.automatic()
                .filter(automatic -> handlers.containsKey(action.kind()))
                .filter(PendingAction.Automatic::reversible)
                .filter(automatic -> action.status() == PendingAction.Status.DONE)
                .flatMap(automatic -> action.decidedAt())
                .map(done -> done.plus(undoWindow));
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

    /**
     * 사람이 카드의 [수정하기]로 연 앱 화면에서 저장했다 — 카드를 {@link PendingAction.Closure.Reason#DONE_IN_APP}으로 닫는다. 실행기는 부르지
     * 않고 카드 말고는 아무것도 쓰지 않는다(일은 앱 화면이 이미 했다). 기다리는 카드만 닫고, 두 기기에서 함께 눌러도 한쪽만 닫는다.
     *
     * @return 닫은 카드
     * @throws PendingActionNotFoundException 없음·남의 것·시간 지남
     * @throws PendingActionDecidedException 이미 정해졌다
     */
    public PendingAction doneInApp(UUID userId, UUID actionId) {
        waiting(userId, actionId);
        if (!store.close(
                userId,
                actionId,
                PendingAction.Status.PENDING,
                new PendingAction.Closure(PendingAction.Closure.Reason.DONE_IN_APP, Optional.empty(), Optional.empty()),
                clock.instant())) {
            throw decided(userId, actionId);
        }
        return store.find(userId, actionId).orElseThrow(() -> new PendingActionNotFoundException(actionId));
    }

    /**
     * 사람이 고친 카드를 새 카드가 갈음한다 — 앞 카드를 {@link PendingAction.Closure.Reason#SUPERSEDED}로 닫고 이 턴을 닫은 턴으로 남긴다. 어느 카드를
     * 고쳤는지는 부른 쪽이 가르고(같은 사람·같은 대화·같은 일인지 도구가 먼저 본다), 여기는 이 사람의 기다리는 카드만 닫는다.
     *
     * @return 닫았으면 참 — 그사이 정해졌거나 남의 것·시간 지난 것이면 거짓
     */
    public boolean supersede(ToolContext context, UUID actionId) {
        UUID userId = context.principal().userId();
        boolean live = store.find(userId, actionId)
                .filter(found -> !found.createdAt().isBefore(cutoff()))
                .isPresent();
        return live
                && store.close(
                        userId,
                        actionId,
                        PendingAction.Status.PENDING,
                        new PendingAction.Closure(
                                PendingAction.Closure.Reason.SUPERSEDED, context.requestId(), Optional.empty()),
                        clock.instant());
    }

    /** 이 사람의 카드 하나. 남의 것이면 비어 있다 — 도구가 정해진 카드의 까닭을 모델에게 옮길 때 읽는다. */
    public Optional<PendingAction> find(UUID userId, UUID actionId) {
        return store.find(userId, actionId);
    }

    private PendingAction waiting(UUID userId, UUID actionId) {
        PendingAction action = store.find(userId, actionId)
                .filter(found -> !found.createdAt().isBefore(cutoff()))
                .filter(found -> handlers.containsKey(found.kind()))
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
