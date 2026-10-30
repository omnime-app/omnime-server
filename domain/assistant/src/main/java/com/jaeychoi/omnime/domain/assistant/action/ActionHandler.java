package com.jaeychoi.omnime.domain.assistant.action;

import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

/**
 * 확인 받은 일 한 종류를 실행한다. 앱 화면이 쓰는 유스케이스를 <b>확인한 사람</b>의 id로 부른다 — 권한 검사(모임장인가, 모임이 아직
 * 있는가)는 그 유스케이스가 그때 다시 한다. 남길 때 본 것을 믿지 않는다.
 *
 * <p>규칙에 걸리면 그 유스케이스의 예외를 그대로 던진다. 앱의 같은 화면과 같은 오류가 된다. 앱 화면이 HTTP 경계에서 하는 검사(금칙어
 * 등)도 여기서 한다 — 카드는 그 화면의 요청을 거치지 않는다.
 */
public interface ActionHandler {

    String kind();

    /**
     * @param input 사람이 카드에서 채운 값(일정 조율의 내 답 등). 채울 것이 없는 카드는 빈 객체다
     * @return 사람에게 돌려줄 것(새 모임 id 등). 없으면 비어 있다
     */
    Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input);

    /**
     * 사람이 누르지 않고 바로 할 때의 실행({@link PendingActions#apply}). 기본은 빈 값으로 채운 확인과 같다. 바로 해서는 안 되는 때를 실행의
     * 잠금 안에서만 알 수 있는 일(마지막 조율 답)은 여기서 그때 걸러 던진다 — 그러면 아무것도 쓰지 않고 기다리는 카드가 된다.
     */
    default Optional<JsonNode> executeNow(UUID userId, JsonNode payload) {
        return execute(userId, payload, JsonNodeFactory.instance.objectNode());
    }

    /**
     * 이 일이 가리키는 대상 — 같은 종류·같은 대상의 카드는 서로를 갈음한다(새 카드가 앞 카드를 닫고, 하나를 실행하면 나머지를 닫는다).
     * 기본은 실행 값의 id 칸들({@link #TARGET_FIELDS})이다. 대상이 없는 일(모임 만들기·메모 쓰기)은 비어 있고 서로 갈음하지 않는다.
     */
    default Optional<String> targetOf(JsonNode payload) {
        StringBuilder key = new StringBuilder();
        for (String field : TARGET_FIELDS) {
            if (payload.hasNonNull(field)) {
                key.append(field)
                        .append('=')
                        .append(payload.get(field).asText())
                        .append(';');
            }
        }
        return key.isEmpty() ? Optional.empty() : Optional.of(key.toString());
    }

    /**
     * 같은 대화 안에서 서로를 갈음하는 열쇠 — {@link #targetOf}가 다른 카드라도(날이 다른 칸) 이것이 같으면 새 카드가 같은 대화의 앞 카드를 닫는다. 같은
     * 사람·같은 일을 다시 말한 것은 고침이라서다("민지 6일 근무 빼 줘" → "아니 11일로"). 대화가 다르면 따로 기다린다. 기본은 없음이다.
     */
    default Optional<String> correctedOf(JsonNode payload) {
        return Optional.empty();
    }

    /**
     * 바로 할 때 실행 직전에 부른다 — 되돌릴 재료(앞의 내 답 등). 되돌리는 길이 없는 일(메모 지우기)은 비어 있다. 실행과 같은 사람의
     * 권한으로 읽는다. 기본은 되돌릴 수 없음이다.
     */
    default Optional<JsonNode> undoOf(UUID userId, JsonNode payload) {
        return Optional.empty();
    }

    /**
     * 바로 한 일을 되돌린다 — {@link #undoOf}가 재료를 준 일만 불린다. 앱 화면이 쓰는 유스케이스를 그 사람의 id로 부르고, 규칙에 걸리면
     * 그 예외를 그대로 던진다(그사이 마감된 조율, 멤버가 든 모임 등).
     *
     * @param undo {@link #undoOf}가 준 재료
     * @param result 실행이 돌려준 것(새 모임 id 등)
     */
    default void undo(UUID userId, JsonNode payload, JsonNode undo, Optional<JsonNode> result) {
        throw new IllegalStateException("pending action kind " + kind() + " cannot be undone");
    }

    /** 대상을 가리키는 실행 값의 칸. */
    java.util.List<String> TARGET_FIELDS =
            java.util.List.of("team", "poll", "schedule", "date", "request", "member", "memo", "proposal");
}
