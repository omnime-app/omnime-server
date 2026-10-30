package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 공유받은 일정에서 나가기 카드. 앱의 [나가기]와 같은 {@link DeleteOrLeaveSchedule#leave}다. 내 일정이면 나갈 수 없고(취소 제안으로),
 * 모임 일정은 모임의 참여 답으로 빠진다.
 */
@RequiredArgsConstructor
public final class ProposeLeaveScheduleTool implements AgentTool, ActionHandler {
    static final String KIND = "leave_schedule";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_leave_schedule",
            "Propose leaving a schedule someone else shared with the user. The user confirms it on a card.",
            List.of(ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the shared schedule")),
            "나가기 준비 중");

    private final Supplier<PendingActions> actions;
    private final ViewSchedule viewSchedule;
    private final DeleteOrLeaveSchedule deleteOrLeaveSchedule;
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
        ViewedSchedule viewed;
        try {
            viewed = viewSchedule.view(context.principal().userId(), input.ref("schedule"));
        } catch (ScheduleNotFoundException hidden) {
            return ToolOutput.note("not_proposed", "NOT_FOUND");
        }
        if (viewed.access().isOwner()) {
            return ToolOutput.note("not_proposed", "OWN_SCHEDULE_USE_CANCEL");
        }
        if (viewed.access().teamPlace().isPresent()) {
            return ToolOutput.note("not_proposed", "TEAM_SCHEDULE_ANSWER_INSTEAD");
        }
        String title =
                viewed.schedule().title() == null ? "" : viewed.schedule().title();
        ObjectNode payload =
                json.createObjectNode().put("schedule", viewed.schedule().id().toString());
        ActionCards.entry(
                payload.putObject("shown")
                        .put("scheduleId", viewed.schedule().id().toString())
                        .put("title", title),
                ActionCards.screen("schedule_detail")
                        .put("scheduleId", viewed.schedule().id().toString()),
                null);
        return ActionCards.offer(
                actions.get(), context, KIND, payload, "공유받은 ‘" + ActionCards.clipped(title) + "’에서 나가요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        deleteOrLeaveSchedule.leave(
                userId, UUID.fromString(payload.path("schedule").asText()));
        return Optional.empty();
    }
}
