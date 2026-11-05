package com.jaeychoi.omnime.app.api.config.assistant.shift;

import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;

/**
 * 개인 근무 도구의 고르기 카드 — 근무 종류가 둘, 그날 근무가 둘일 때 그것만 묻는다. 고르는 것은 아무것도 바꾸지 않는다. 앱이 보기 하나를 눌러
 * 확인({@code {"option": i}})하면 그 보기의 {@code reply}를 돌려주고, 앱은 그 글을 사람의 다음 말로 보낸다 — 고른 뒤의 일(카드)은 그 말로 다시
 * 만든다. 서버가 짓는 보기 밖의 글은 받지 않는다.
 *
 * <p>종류 이름은 근무 에이전트 때의 {@code roster_choice} 그대로다 — 앱이 이 이름으로 고르기 카드를 그리고, 이미 남은 카드도 같은 이름이다.
 */
public final class ChoiceCards implements ActionHandler {
    public static final String KIND = "roster_choice";

    @Override
    public String kind() {
        return KIND;
    }

    /** 같은 대화에 고르기 카드가 여럿이어도 서로 닫지 않는다 — 다른 것을 묻는다. */
    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.empty();
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        JsonNode options = payload.path("shown").path("options");
        int picked = input.path("option").asInt(-1);
        if (picked < 0 || picked >= options.size()) {
            throw new InvalidRosterException(InvalidRosterException.Reason.INVALID_CHOICE, "pick one of the options");
        }
        JsonNode option = options.get(picked);
        return Optional.of(JsonNodeFactory.instance
                .objectNode()
                .put("option", picked)
                .put("reply", option.path("reply").asText()));
    }
}
