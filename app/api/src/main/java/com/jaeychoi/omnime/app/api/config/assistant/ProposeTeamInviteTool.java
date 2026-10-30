package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.invite.GetTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.OwnedTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.RenewTeamInvite;

import lombok.RequiredArgsConstructor;

/**
 * 초대 링크 카드 — 지금 링크를 보이거나 새로 만든다(새로 만들면 옛 링크·코드는 그 순간 쓸 수 없다). 링크와 코드는 누른 뒤의 결과로만
 * 사람에게 간다. <b>모델에게는 가지 않는다</b> — 들어오는 열쇠라서.
 */
@RequiredArgsConstructor
public final class ProposeTeamInviteTool implements AgentTool, ActionHandler {
    static final String KIND = "team_invite";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_team_invite",
            "Propose showing a group's invite link and code, or making a new one (the old link stops working). "
                    + "Only the group leader can. The link is shown to the user after they confirm; you never see it.",
            List.of(
                    ToolParam.ref("team", AssistantKinds.TEAM, "the group"),
                    ToolParam.flag("renew", "true only if the user asked for a new link")),
            "초대 링크 준비 중");

    private final TeamDesk desk;
    private final GetTeamInvite getTeamInvite;
    private final RenewTeamInvite renewTeamInvite;
    private final TeamProperties teamProperties;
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
        // 끝났거나 지운 모임의 초대는 쓸 수 없다(새로 만들기는 앱도 410).
        if (!owned.get().isActive()) {
            return ToolOutput.note("not_proposed", TeamDesk.NOT_ACTIVE);
        }
        boolean renew = input.bool("renew").orElse(false);
        String name = TeamDesk.nameOf(owned.get());
        ObjectNode payload =
                json.createObjectNode().put("team", owned.get().id().toString()).put("renew", renew);
        ActionCards.entry(
                payload.putObject("shown")
                        .put("teamId", owned.get().id().toString())
                        .put("teamName", name)
                        .put("renew", renew),
                ActionCards.screen("team_members")
                        .put("teamId", owned.get().id().toString()),
                null);
        return desk.offer(
                context, KIND, payload, renew ? "‘" + name + "’ 초대 링크를 새로 만들어요" : "‘" + name + "’ 초대 링크를 보여 드려요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID teamId = UUID.fromString(payload.path("team").asText());
        OwnedTeamInvite owned = payload.path("renew").asBoolean()
                ? renewTeamInvite.renew(userId, teamId)
                : getTeamInvite.get(userId, teamId);
        ObjectNode result = json.createObjectNode()
                .put("teamId", teamId.toString())
                .put("live", owned.live())
                .put("expiresAt", owned.invite().expiresAt().toString());
        if (owned.issued() != null) {
            result.put("url", teamProperties.urlOf(owned.issued().token()));
            result.put("code", owned.issued().code());
        }
        return Optional.of(result);
    }
}
