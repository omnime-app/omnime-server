package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Instant;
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
import com.jaeychoi.omnime.domain.team.EndPolicy;
import com.jaeychoi.omnime.domain.team.InvalidTeamException;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.TeamVisibility;
import com.jaeychoi.omnime.domain.team.manage.EditTeam;

import lombok.RequiredArgsConstructor;

/**
 * 모임 정보 바꾸기 카드 — 이름·설명·색. 말하지 않은 칸은 지금 값 그대로다. 카드를 남길 때의 판({@code version})으로 고치므로, 그사이
 * 앱에서 누가 고쳤으면 누를 때 앱과 같은 충돌 오류가 된다. 금칙어는 앱의 고치기 화면처럼 본다.
 */
@RequiredArgsConstructor
public final class ProposeEditTeamTool implements AgentTool, ActionHandler {
    static final String KIND = "edit_team";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_edit_team",
            "Propose changing a group's name, description or color. Only the group leader can. The user confirms it on a card.",
            List.of(
                    ToolParam.ref("team", AssistantKinds.TEAM, "the group"),
                    ToolParam.optionalText("name", "new name, up to 20 characters"),
                    ToolParam.optionalText("description", "new description, up to 100 characters"),
                    ToolParam.optionalText("color", "new color #RRGGBB")),
            "모임 정보 바꾸기 준비 중");

    private final TeamDesk desk;
    private final ContentFilter words;
    private final EditTeam editTeam;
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
        Optional<Team> owned = desk.owned(context, input.ref("team"));
        if (owned.isEmpty()) {
            return ToolOutput.note("not_proposed", TeamDesk.NOT_OWNER);
        }
        Team team = owned.get();
        if (!team.isActive()) {
            return ToolOutput.note("not_proposed", TeamDesk.NOT_ACTIVE);
        }
        TeamDraft draft;
        try {
            draft = new TeamDraft(
                    input.text("name").orElse(team.name()),
                    input.text("description").orElse(team.description()),
                    team.imageAssetId(),
                    input.text("color").orElse(team.color()),
                    team.visibility(),
                    team.joinPolicy(),
                    team.endsAt(),
                    team.endPolicy());
        } catch (InvalidTeamException wrong) {
            return ToolOutput.note("not_proposed", wrong.reason().name());
        }
        if (!TeamDesk.allowed(words, draft)) {
            return ToolOutput.note("not_proposed", TeamDesk.NOT_ALLOWED);
        }
        ObjectNode payload = json.createObjectNode();
        payload.put("team", team.id().toString());
        payload.put("version", team.version());
        payload.put("name", draft.name());
        payload.put("description", draft.description());
        payload.put(
                "imageAssetId",
                draft.imageAssetId() == null ? null : draft.imageAssetId().toString());
        payload.put("color", draft.color());
        payload.put(
                "visibility",
                draft.visibility() == null ? null : draft.visibility().name());
        payload.put(
                "joinPolicy",
                draft.joinPolicy() == null ? null : draft.joinPolicy().name());
        payload.put("endsAt", draft.endsAt() == null ? null : draft.endsAt().toString());
        payload.put(
                "endPolicy",
                draft.endPolicy() == null ? null : draft.endPolicy().name());
        ObjectNode shown = payload.putObject("shown");
        shown.put("teamId", team.id().toString());
        shown.put("fromName", TeamDesk.nameOf(team));
        shown.put("name", draft.name());
        shown.put("description", draft.description());
        shown.put("color", draft.color());
        ObjectNode info =
                ActionCards.screen("team_info").put("teamId", team.id().toString());
        ActionCards.entry(
                shown,
                info,
                ActionCards.edit(
                        info,
                        ActionCards.prefill()
                                .put("name", draft.name())
                                .put("description", draft.description())
                                .put("color", draft.color())));
        return desk.offer(context, KIND, payload, "‘" + TeamDesk.nameOf(team) + "’ 모임 정보를 바꿔요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID teamId = UUID.fromString(payload.path("team").asText());
        TeamDraft draft = new TeamDraft(
                payload.path("name").asText(),
                text(payload, "description"),
                Optional.ofNullable(text(payload, "imageAssetId"))
                        .map(UUID::fromString)
                        .orElse(null),
                payload.path("color").asText(),
                Optional.ofNullable(text(payload, "visibility"))
                        .map(TeamVisibility::valueOf)
                        .orElse(null),
                Optional.ofNullable(text(payload, "joinPolicy"))
                        .map(JoinPolicy::valueOf)
                        .orElse(null),
                Optional.ofNullable(text(payload, "endsAt")).map(Instant::parse).orElse(null),
                Optional.ofNullable(text(payload, "endPolicy"))
                        .map(EndPolicy::valueOf)
                        .orElse(null));
        TeamDesk.requireAllowed(words, draft);
        editTeam.edit(userId, teamId, payload.path("version").asLong(), draft, false);
        return Optional.of(json.createObjectNode().put("teamId", teamId.toString()));
    }

    private static String text(JsonNode payload, String field) {
        JsonNode node = payload.get(field);
        return node == null || node.isNull() ? null : node.asText();
    }
}
