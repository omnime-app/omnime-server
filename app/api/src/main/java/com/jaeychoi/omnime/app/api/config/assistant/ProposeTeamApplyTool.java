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
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.respond.ApplyToTeamSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정 참여 신청 카드("토요일 러닝 나도 갈래") — 신청하기·신청 취소. 일정 주인에게 알림이 가서 사람이 누른다. 신청할 수 있는 자리인지는
 * 앱과 같은 {@link ApplyToTeamSchedule}이 누를 때 본다. 참여 요청을 받은 일정의 답은 {@code propose_invite_answer}다.
 */
@RequiredArgsConstructor
public final class ProposeTeamApplyTool implements AgentTool, ActionHandler {
    static final String KIND = "team_apply";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_team_apply",
            "Propose asking to join a group schedule the user was not invited to (my_place CAN_APPLY), or taking that "
                    + "request back. The user confirms it on a card.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the group schedule"),
                    ToolParam.flag("cancel", "true to take back the join request")),
            "참여 신청 준비 중");

    private final Supplier<PendingActions> actions;
    private final ViewSchedule viewSchedule;
    private final ApplyToTeamSchedule applyToTeamSchedule;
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
        if (viewed.access().teamPlace().isEmpty()) {
            return ToolOutput.note("not_proposed", "NOT_A_GROUP_SCHEDULE");
        }
        boolean cancel = input.bool("cancel").orElse(false);
        // 앱과 같은 자리 규칙(ApplyToTeamSchedule) — 신청은 신청할 수 있는 자리에서만, 거두기는 신청해 둔 자리에서만.
        MyPlace place = viewed.access().teamPlace().get();
        if (!cancel && place == MyPlace.APPLIED) {
            return ToolOutput.note("not_proposed", "ALREADY_APPLIED");
        }
        if (!cancel && (place == MyPlace.INVITED || place == MyPlace.DECLINED)) {
            return ToolOutput.note("not_proposed", "INVITED_ANSWER_INSTEAD");
        }
        if (!cancel && place != MyPlace.CAN_APPLY) {
            return ToolOutput.note("not_proposed", "CANNOT_APPLY");
        }
        if (cancel && place != MyPlace.APPLIED) {
            return ToolOutput.note("not_proposed", "NOT_APPLIED");
        }
        String title =
                viewed.schedule().title() == null ? "" : viewed.schedule().title();
        ObjectNode payload = json.createObjectNode()
                .put("schedule", viewed.schedule().id().toString())
                .put("cancel", cancel);
        ActionCards.entry(
                payload.putObject("shown")
                        .put("scheduleId", viewed.schedule().id().toString())
                        .put("title", title)
                        .put("cancel", cancel),
                ActionCards.screen("schedule_detail")
                        .put("scheduleId", viewed.schedule().id().toString()),
                null);
        String summary = "‘" + ActionCards.clipped(title) + "’ " + (cancel ? "참여 신청을 거둬요" : "참여를 신청해요");
        return ActionCards.offer(actions.get(), context, KIND, payload, summary);
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID scheduleId = UUID.fromString(payload.path("schedule").asText());
        var place = payload.path("cancel").asBoolean()
                ? applyToTeamSchedule.cancel(userId, scheduleId)
                : applyToTeamSchedule.apply(userId, scheduleId);
        return Optional.of(json.createObjectNode().put("myPlace", place.name()));
    }
}
