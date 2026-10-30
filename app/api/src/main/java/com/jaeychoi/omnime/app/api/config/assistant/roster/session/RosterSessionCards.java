package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;

/**
 * 근무표 만들기 세션의 보이는 조각(기획 7-2절) — 적용되는 근무 규칙({@code roster_session_rule}), 근무 조건 브리핑({@code roster_session_brief}),
 * 근무할 멤버({@code roster_session_members}). 아무것도 바꾸지 않는다. 보기 버튼({@code shown.options}: [다른 규칙]·[그대로])을 누르면
 * ({@code {"option": i}}) 그 보기의 {@code reply}를 돌려주고, 앱은 그 글을 사람의 다음 말로 보낸다 — 근무 에이전트의 고르기 카드와 같은
 * 약속이다. 세션의 같은 조각은 새것이 앞것을 닫는다.
 */
public final class RosterSessionCards implements ActionHandler {
    public static final String RULE = "roster_session_rule";
    public static final String BRIEF = "roster_session_brief";
    public static final String MEMBERS = "roster_session_members";

    private final String kind;

    private RosterSessionCards(String kind) {
        this.kind = kind;
    }

    /** 세 조각의 실행기. */
    public static List<RosterSessionCards> all() {
        return List.of(new RosterSessionCards(RULE), new RosterSessionCards(BRIEF), new RosterSessionCards(MEMBERS));
    }

    @Override
    public String kind() {
        return kind;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("roster-session=" + payload.path("session").asText());
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        JsonNode options = payload.path("shown").path("options");
        int picked = input.path("option").asInt(-1);
        if (picked < 0 || picked >= options.size()) {
            throw new InvalidRosterException(InvalidRosterException.Reason.INVALID_CHOICE, "pick one of the options");
        }
        return Optional.of(JsonNodeFactory.instance
                .objectNode()
                .put("option", picked)
                .put("reply", options.get(picked).path("reply").asText()));
    }
}
