package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Map;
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
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.manage.LeavePreview;
import com.jaeychoi.omnime.domain.team.manage.LeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.LeftTeam;
import com.jaeychoi.omnime.domain.team.manage.OwnerCannotLeaveTeamException;
import com.jaeychoi.omnime.domain.team.manage.PreviewLeaveTeam;

import lombok.RequiredArgsConstructor;

/**
 * 모임 나가기 카드. 앱의 나가기 확인처럼 미리 보기({@link PreviewLeaveTeam})로 무엇이 사라지는지 카드에 싣는다. 내가 관리하는 일정을 넘길
 * 사람을 골라야 하면 카드를 내지 않고 앱에서 고르게 한다 — 사람마다 고르는 화면이 필요한 일이다. 멤버가 남은 모임장은 먼저 넘겨야 한다.
 */
@RequiredArgsConstructor
public final class ProposeLeaveTeamTool implements AgentTool, ActionHandler {
    static final String KIND = "leave_team";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_leave_team",
            "Propose leaving a group. The user confirms it on a card that says what leaves their calendar.",
            List.of(ToolParam.ref("team", AssistantKinds.TEAM, "the group")),
            "모임 나가기 준비 중");

    private final TeamDesk desk;
    private final PreviewLeaveTeam previewLeaveTeam;
    private final LeaveTeam leaveTeam;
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
        UUID teamId = input.ref("team");
        Optional<String> name = desk.nameOf(context, teamId);
        if (name.isEmpty()) {
            return ToolOutput.note("not_proposed", "NOT_FOUND");
        }
        LeavePreview preview;
        try {
            preview = previewLeaveTeam.preview(context.principal().userId(), teamId);
        } catch (TeamNotFoundException hidden) {
            return ToolOutput.note("not_proposed", "NOT_FOUND");
        } catch (OwnerCannotLeaveTeamException leader) {
            return ToolOutput.note("not_proposed", "LEADER_MUST_HAND_OVER_FIRST");
        }
        if (!preview.outlook().needsManager().isEmpty()) {
            return ToolOutput.note("not_proposed", "PICK_WHO_TAKES_OVER_YOUR_SCHEDULES_IN_THE_APP");
        }
        ObjectNode payload = json.createObjectNode().put("team", teamId.toString());
        payload.putObject("shown")
                .put("teamId", teamId.toString())
                .put("teamName", name.get())
                .put("loneOwner", preview.loneOwner())
                .put("schedulesLeavingCalendar", preview.outlook().schedulesLeavingCalendar())
                .put("deletedOnLeave", preview.outlook().deletedOnLeave().size());
        ActionCards.entry(
                (ObjectNode) payload.get("shown"),
                ActionCards.screen("team_detail").put("teamId", teamId.toString()),
                null);
        return desk.offer(context, KIND, payload, "‘" + name.get() + "’ 모임에서 나가요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        LeftTeam left =
                leaveTeam.leave(userId, UUID.fromString(payload.path("team").asText()), Map.of());
        return Optional.of(json.createObjectNode().put("teamDeleted", left.teamDeleted()));
    }
}
