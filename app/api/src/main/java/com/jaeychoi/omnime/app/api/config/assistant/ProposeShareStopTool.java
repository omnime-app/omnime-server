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
import com.jaeychoi.omnime.domain.schedule.sharing.manage.StopSharing;

import lombok.RequiredArgsConstructor;

/** 공유 멈추기 카드 — 누르면 링크를 모두 지우고 함께하는 사람을 모두 뺀다. 내 일정은 남는다. 앱의 "공유 멈추기"와 같다. */
@RequiredArgsConstructor
public final class ProposeShareStopTool implements AgentTool, ActionHandler {
    static final String KIND = "share_stop";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_share_stop",
            "Propose stopping all sharing of a personal schedule: every link is removed and everyone leaves it. "
                    + "The schedule stays. The user confirms it on a card.",
            List.of(ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule")),
            "공유 멈추기 준비 중");

    private final ShareDesk desk;
    private final StopSharing stopSharing;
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
        Optional<ShareDesk.Owned> found = desk.owned(context, input.ref("schedule"));
        if (found.isEmpty()) {
            return ToolOutput.note("not_proposed", ShareDesk.NOT_OWNER);
        }
        ShareDesk.Owned owned = found.get();
        if (owned.ofTeam()) {
            return ToolOutput.note("not_proposed", ShareDesk.TEAM_SCHEDULE);
        }
        if (!owned.isShared()) {
            return ToolOutput.note("not_proposed", "NOT_SHARING");
        }
        ObjectNode payload =
                json.createObjectNode().put("schedule", owned.scheduleId().toString());
        ActionCards.entry(
                payload.putObject("shown")
                        .put("scheduleId", owned.scheduleId().toString())
                        .put("title", owned.title())
                        .put("people", owned.others().size()),
                ActionCards.screen("schedule_detail")
                        .put("scheduleId", owned.scheduleId().toString()),
                null);
        return desk.offer(context, KIND, payload, "‘" + ActionCards.clipped(owned.title()) + "’ 공유를 멈춰요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        stopSharing.stop(userId, UUID.fromString(payload.path("schedule").asText()));
        return Optional.empty();
    }
}
