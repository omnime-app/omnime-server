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
import com.jaeychoi.omnime.domain.team.manage.DeleteTeam;

import lombok.RequiredArgsConstructor;

/** 모임 지우기 카드. 앱과 같이 삭제 대기로 보내 7일 안에 되살릴 수 있고, 앞으로 일정이 있으면 누를 때 막힌다. */
@RequiredArgsConstructor
public final class ProposeDeleteTeamTool implements AgentTool, ActionHandler {
    static final String KIND = "delete_team";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_delete_team",
            "Propose deleting a group. Only the group leader can. It can be restored for 7 days. "
                    + "The user confirms it on a card.",
            List.of(ToolParam.ref("team", AssistantKinds.TEAM, "the group")),
            "모임 지우기 준비 중");

    private final TeamDesk desk;
    private final DeleteTeam deleteTeam;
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
        if (team.isPendingDelete()) {
            return ToolOutput.note("not_proposed", TeamDesk.DELETED);
        }
        // 앞으로 일정이 있으면 앱도 지우지 못한다(409) — 일정을 먼저 정리해야 한다.
        if (deleteTeam.blockedByUpcomingSchedules(team.id())) {
            return ToolOutput.note("not_proposed", "GROUP_HAS_UPCOMING_SCHEDULES");
        }
        ObjectNode payload = json.createObjectNode().put("team", team.id().toString());
        ActionCards.entry(
                payload.putObject("shown").put("teamId", team.id().toString()).put("teamName", TeamDesk.nameOf(team)),
                ActionCards.screen("team_detail").put("teamId", team.id().toString()),
                null);
        return desk.offer(context, KIND, payload, "‘" + TeamDesk.nameOf(team) + "’ 모임을 지워요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        deleteTeam.delete(userId, UUID.fromString(payload.path("team").asText()));
        return Optional.empty();
    }
}
