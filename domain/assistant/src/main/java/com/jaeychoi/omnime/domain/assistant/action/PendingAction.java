package com.jaeychoi.omnime.domain.assistant.action;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 에이전트가 사람의 확인을 기다리며 남긴 일 하나 — 모임 만들기, 멤버 내보내기처럼 되돌리기 어렵거나 남에게 닿는 일. 확인 카드가 이것을
 * 보여 주고, 사람이 누르면 그때 그 사람의 권한으로 다시 검사한 뒤 실행한다({@link ConfirmPendingAction}).
 *
 * <p>모델은 이것을 실행하지 못한다. 남기는 일만 한다.
 *
 * @param kind 무슨 일인지. {@link ActionHandler#kind()}와 맞는다
 * @param payload 실행에 쓸 값. 서버가 참조를 풀어 채운 것이고 모델의 글이 id가 될 길은 없다
 * @param summary 카드에 보일 한 줄(서버가 짓는다)
 * @param result 실행한 뒤 돌려줄 것(새 모임 id, 초대 주소 등). 실행 전이거나 돌려줄 것이 없으면 비어 있다
 * @param closure 사람이 거절하지 않았는데 서버가 닫았으면 그 까닭. 상태는 {@link Status#DECLINED}다 — 앱은 모르는 상태를 기다림으로
 *     읽어서 새 상태를 두지 않는다
 * @param automatic 카드를 기다리지 않고 바로 한 일이면 그 기록({@link Automatic}). 상태는 처음부터 {@link Status#DONE}이다. 카드로
 *     기다린 일은 비어 있다
 */
public record PendingAction(
        UUID id,
        UUID userId,
        UUID conversationId,
        Optional<UUID> requestId,
        String kind,
        JsonNode payload,
        String summary,
        Status status,
        Instant createdAt,
        Optional<Instant> decidedAt,
        Optional<JsonNode> result,
        Optional<Closure> closure,
        Optional<Automatic> automatic) {

    public enum Status {
        /** 확인을 기다린다. */
        PENDING,
        /** 확인을 받아 실행하는 중이다. 두 번 누르기를 막는 자리다. */
        RUNNING,
        DONE,
        DECLINED
    }

    /**
     * 서버가 카드를 닫은 까닭.
     *
     * @param byRequestId 닫게 한 요청(턴) — 같은 대상의 새 카드를 낸 턴. 그 턴이 "앞 카드를 닫았어요"를 그린다
     * @param message 사람에게 보일 한 줄(다시 눌러도 안 될 실패의 까닭). 그 밖에는 비어 있다
     */
    public record Closure(Reason reason, Optional<UUID> byRequestId, Optional<String> message) {
        public enum Reason {
            /** 같은 종류·같은 대상의 새 카드가 나왔다. */
            SUPERSEDED,
            /** 같은 대상의 다른 카드를 눌러 실행했다. */
            SIBLING_DONE,
            /** 눌렀지만 다시 눌러도 될 수 없는 까닭으로 막혔다(끝난 모임·마감된 조율·없어진 대상). */
            CANNOT_SUCCEED,
            /** 대화에서 "그거 하지 마"로 닫았다. */
            DISMISSED,
            /**
             * 사람이 카드의 [수정하기]로 연 앱 화면에서 저장했다 — 그만둔 것이 아니라 한 것이다. 카드의 일은 실행하지 않았고 앱 화면이 했다.
             * 앱은 "화면에서 저장했어요"로 그린다.
             */
            DONE_IN_APP
        }

        public Closure {
            Objects.requireNonNull(reason, "reason");
            byRequestId = byRequestId == null ? Optional.empty() : byRequestId;
            message = message == null ? Optional.empty() : message;
        }
    }

    /**
     * 자동 모드에서 확신이 하한을 넘어 바로 한 일(2026-10-29). 앱은 "했어요" 카드로 그리고, 되돌릴 수 있으면 [되돌리기]를 단다.
     *
     * @param undo 되돌릴 재료 — 실행 직전에 실행기가 읽은 앞 모습(앞의 내 답 등). 비어 있으면 되돌릴 수 없는 일이다
     * @param undoneAt 되돌린 때. 되돌리지 않았으면 비어 있다
     */
    public record Automatic(Optional<JsonNode> undo, Optional<Instant> undoneAt) {
        public Automatic {
            undo = undo == null ? Optional.empty() : undo;
            undoneAt = undoneAt == null ? Optional.empty() : undoneAt;
        }

        /** 아직 되돌릴 수 있는 재료가 있는가. 기한은 {@link PendingActions#undoableUntil}이 본다. */
        public boolean reversible() {
            return undo.isPresent() && undoneAt.isEmpty();
        }
    }

    /** 바로 하지 않은 카드. */
    public PendingAction(
            UUID id,
            UUID userId,
            UUID conversationId,
            Optional<UUID> requestId,
            String kind,
            JsonNode payload,
            String summary,
            Status status,
            Instant createdAt,
            Optional<Instant> decidedAt,
            Optional<JsonNode> result,
            Optional<Closure> closure) {
        this(
                id,
                userId,
                conversationId,
                requestId,
                kind,
                payload,
                summary,
                status,
                createdAt,
                decidedAt,
                result,
                closure,
                Optional.empty());
    }

    /** 서버가 닫지 않은 카드. */
    public PendingAction(
            UUID id,
            UUID userId,
            UUID conversationId,
            Optional<UUID> requestId,
            String kind,
            JsonNode payload,
            String summary,
            Status status,
            Instant createdAt,
            Optional<Instant> decidedAt,
            Optional<JsonNode> result) {
        this(
                id,
                userId,
                conversationId,
                requestId,
                kind,
                payload,
                summary,
                status,
                createdAt,
                decidedAt,
                result,
                Optional.empty());
    }

    public PendingAction {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(conversationId, "conversationId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        requestId = requestId == null ? Optional.empty() : requestId;
        summary = summary == null ? "" : summary;
        decidedAt = decidedAt == null ? Optional.empty() : decidedAt;
        result = result == null ? Optional.empty() : result;
        closure = closure == null ? Optional.empty() : closure;
        automatic = automatic == null ? Optional.empty() : automatic;
    }

    /** 바로 한 일인가. */
    public boolean autoApplied() {
        return automatic.isPresent();
    }
}
