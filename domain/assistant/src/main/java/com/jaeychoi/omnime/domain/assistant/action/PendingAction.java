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
        Optional<JsonNode> result) {

    public enum Status {
        /** 확인을 기다린다. */
        PENDING,
        /** 확인을 받아 실행하는 중이다. 두 번 누르기를 막는 자리다. */
        RUNNING,
        DONE,
        DECLINED,
        /** 실행했지만 규칙에 걸렸다(그사이 모임장이 바뀌었다 등). 다시 실행하지 않는다 — 새로 말하면 새 카드다. */
        FAILED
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
    }
}
