package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.team.InvalidTeamException;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.manage.CreatedTeam;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/**
 * 모임 만들기 카드. 이름·설명·색만 받고 나머지는 앱의 기본값(비공개·모임장이 받으면·끝나는 날 없음)이다. 모임 수 한도는 카드를 내밀기
 * 전에 {@link CreateTeam#requireRoom}과 같은 셈으로 보고({@code TEAM_LIMIT}), 누를 때 다시 본다.
 * 이름·설명은 남에게 보이는 글이라 앱의 만들기 화면처럼 금칙어를 본다 — 남길 때 한 번, 누를 때 다시.
 */
@RequiredArgsConstructor
public final class ProposeCreateTeamTool implements AgentTool, ActionHandler {
    static final String KIND = "create_team";
    /** 색을 말하지 않았을 때. 앱의 모임 색 고르기 첫 칸이다. */
    static final String DEFAULT_COLOR = "#FF8A00";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_create_team",
            "Propose creating a new group with the user as its leader. The user confirms it on a card.",
            List.of(
                    ToolParam.text("name", "group name, up to 20 characters"),
                    ToolParam.optionalText("description", "up to 100 characters"),
                    ToolParam.optionalText("color", "#RRGGBB, only if the user named a color")),
            "모임 만들기 준비 중");

    private final TeamDesk desk;
    private final ContentFilter words;
    private final CreateTeam createTeam;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        TeamDraft draft;
        try {
            draft = draftOf(
                    input.requireText("name"),
                    input.text("description").orElse(null),
                    input.text("color").orElse(DEFAULT_COLOR));
        } catch (InvalidTeamException wrong) {
            return ToolOutput.note("not_proposed", wrong.reason().name());
        }
        if (!TeamDesk.allowed(words, draft)) {
            return ToolOutput.note("not_proposed", TeamDesk.NOT_ALLOWED);
        }
        try {
            createTeam.requireRoom(context.principal().userId());
        } catch (PlanLimitExceededException full) {
            return ToolOutput.note("not_proposed", full.limit().name());
        }
        ObjectNode payload = json.createObjectNode();
        payload.put("name", draft.name());
        payload.put("description", draft.description());
        payload.put("color", draft.color());
        payload.set("shown", payload.deepCopy());
        return desk.offer(context, KIND, payload, "‘" + draft.name() + "’ 모임을 만들어요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        CreatedTeam created = createTeam.create(
                userId,
                draftOf(
                        payload.path("name").asText(),
                        payload.path("description").isNull()
                                ? null
                                : payload.path("description").asText(null),
                        payload.path("color").asText()));
        return Optional.of(
                json.createObjectNode().put("teamId", created.team().id().toString()));
    }

    private static TeamDraft draftOf(String name, String description, String color) {
        return new TeamDraft(name, description, null, color, null, null, null, null);
    }
}
