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
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.manage.RestoreTeam;

import lombok.RequiredArgsConstructor;

/** 지운 모임 되살리기 카드 — 삭제 대기(7일) 안의 모임만, 모임장만. 앱의 [되살리기]와 같은 {@link RestoreTeam}이 누를 때 다시 본다. */
@RequiredArgsConstructor
public final class ProposeRestoreTeamTool implements AgentTool, ActionHandler {
    static final String KIND = "restore_team";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_restore_team",
            "Propose bringing back a group the user deleted within the last 7 days. Only the leader can. "
                    + "The user confirms it on a card.",
            List.of(ToolParam.ref("team", AssistantKinds.TEAM, "the deleted group")),
            "모임 되살리기 준비 중");

    private final TeamDesk desk;
    private final RestoreTeam restoreTeam;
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
        if (!team.isPendingDelete()) {
            return ToolOutput.note("not_proposed", "GROUP_IS_NOT_DELETED");
        }
        ObjectNode payload = json.createObjectNode().put("team", team.id().toString());
        // 지운(삭제 대기) 모임은 모임 상세가 열리지 않는다 — 함께 탭의 지운 모임 자리로 간다.
        ActionCards.entry(
                payload.putObject("shown").put("teamId", team.id().toString()).put("teamName", TeamDesk.nameOf(team)),
                ActionCards.screen("together"),
                null);
        return desk.offer(context, KIND, payload, "‘" + TeamDesk.nameOf(team) + "’ 모임을 되살려요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        restoreTeam.restore(userId, UUID.fromString(payload.path("team").asText()));
        return Optional.empty();
    }
}
