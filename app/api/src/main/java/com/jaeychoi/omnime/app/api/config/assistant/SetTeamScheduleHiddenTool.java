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
import com.jaeychoi.omnime.domain.schedule.team.respond.DismissTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleDismissNotAllowedException;

import lombok.RequiredArgsConstructor;

/**
 * 신청할 수 있는 모임 일정을 내 목록에서 숨기거나 다시 보이기("관심 없음"). 나만 보는 목록의 표시라 남에게 닿지 않고 되돌릴 수 있어 바로 한다 —
 * 앱의 [관심 없음]과 같은 {@link DismissTeamSchedule}이다.
 *
 * <p><b>남의 글을 읽은 턴에는 바로 하지 않고 숨기기 카드({@value #KIND})를 낸다</b>({@link AutoApply#askedFirst}) — 모임 일정의 제목·메모는 남이 쓴
 * 글이라 그 안의 지시로 고른 일정일 수 있다. 누르면 같은 {@link DismissTeamSchedule}로 한다(자리는 그때 다시 본다). 카드 본문은 그 모임 일정을
 * 연다({@code shown.open}). 고칠 세부가 없어 [수정하기]는 없다({@code shown.edit}이 비어 있다).
 */
@RequiredArgsConstructor
public final class SetTeamScheduleHiddenTool implements AgentTool, ActionHandler {
    static final String KIND = "team_schedule_hidden";

    private static final ToolSpec SPEC = new ToolSpec(
            "set_team_schedule_hidden",
            "Hide a group schedule the user could ask to join from their list, or show a hidden one again.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the group schedule"),
                    ToolParam.flag("hidden", "true to hide, false to show again")),
            "모임 일정 숨기는 중");

    private final Supplier<PendingActions> actions;
    private final DismissTeamSchedule dismissTeamSchedule;
    private final ViewSchedule viewSchedule;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean cardWhenTainted() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        boolean hide = input.bool("hidden").orElse(true);
        if (context.tainted()) {
            return AutoApply.askedFirst(offer(context, input.ref("schedule"), hide));
        }
        try {
            apply(context.principal().userId(), input.ref("schedule"), hide);
        } catch (ScheduleNotFoundException hidden) {
            return ToolOutput.note("not_changed", "NOT_FOUND");
        } catch (TeamScheduleDismissNotAllowedException notApplicable) {
            return ToolOutput.note("not_changed", "ONLY_SCHEDULES_YOU_CAN_ASK_TO_JOIN");
        }
        return ToolOutput.note(hide ? "hidden" : "shown_again", true);
    }

    /** 숨기기·다시 보이기 카드. 숨기기는 지금 신청할 수 있는 자리일 때만 낸다 — 누를 때 다시 본다. */
    private ToolOutput offer(ToolContext context, UUID scheduleId, boolean hide) {
        ViewedSchedule viewed;
        try {
            viewed = viewSchedule.view(context.principal().userId(), scheduleId);
        } catch (ScheduleNotFoundException hidden) {
            return ToolOutput.note("not_changed", "NOT_FOUND");
        }
        if (viewed.access().teamPlace().isEmpty()
                || (hide && viewed.access().teamPlace().get() != MyPlace.CAN_APPLY)) {
            return ToolOutput.note("not_changed", "ONLY_SCHEDULES_YOU_CAN_ASK_TO_JOIN");
        }
        String seen = viewed.hidden().applyTo(viewed.schedule()).title();
        String title = seen == null ? "" : seen;
        String id = scheduleId.toString();
        ObjectNode payload = json.createObjectNode().put("schedule", id).put("hidden", hide);
        ObjectNode shown = payload.putObject("shown")
                .put("scheduleId", id)
                .put("title", title)
                .put("hidden", hide);
        shown.putObject("open").put("screen", "team_schedule").put("scheduleId", id);
        shown.putNull("edit");
        return ActionCards.offer(
                actions.get(),
                context,
                KIND,
                payload,
                "‘" + ActionCards.clipped(title) + "’ 모임 일정을 " + (hide ? "목록에서 숨겨요" : "다시 보여요"));
    }

    private void apply(UUID userId, UUID scheduleId, boolean hide) {
        if (hide) {
            dismissTeamSchedule.dismiss(userId, scheduleId);
        } else {
            dismissTeamSchedule.undismiss(userId, scheduleId);
        }
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        apply(
                userId,
                UUID.fromString(payload.path("schedule").asText()),
                payload.path("hidden").asBoolean(true));
        return Optional.empty();
    }
}
