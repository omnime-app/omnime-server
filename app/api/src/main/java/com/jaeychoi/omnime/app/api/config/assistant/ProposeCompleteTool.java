package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.together.CheckOccurrence;

import lombok.RequiredArgsConstructor;

/**
 * 할 일·챌린지 완료 체크 카드("보고서 다 했어"). 회차 하나를 체크하거나 풀고, 누르면 앱의 체크와 같은 길(함께하는 일정이면 누른 사람의
 * 체크)로 적는다. 체크할 수 있는 자리인지는 그때 다시 본다. 하위 작업 체크는 {@code propose_steps}다.
 */
@RequiredArgsConstructor
public final class ProposeCompleteTool implements AgentTool, ActionHandler {
    static final String KIND = "complete";
    private static final Set<String> CHECKABLE = Set.of("TODO", "CHALLENGE");

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_complete",
            "Propose ticking off a TODO or CHALLENGE schedule as done for one day (or undoing that). "
                    + "The user confirms it on a card.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the TODO or CHALLENGE schedule"),
                    ToolParam.optionalText("date", "which day's occurrence, YYYY-MM-DD (default today)"),
                    ToolParam.flag("undo", "true to mark it not done again"),
                    // 제안 도구처럼 확신을 실어 오는 일이 잦다(실측 10-28: 칸이 없어 거절되자 "완료할 수 없다"고 답했다). 받기만 한다.
                    ToolParam.optionalInteger("confidence", "0-100, ignored")),
            "완료 체크 준비 중");

    private final Supplier<PendingActions> actions;
    private final ViewSchedule viewSchedule;
    private final ScheduleMembers scheduleMembers;
    private final EditSharedSchedule editSharedSchedule;
    private final CheckOccurrence checkOccurrence;
    private final UserTimezoneResolver timezones;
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
        UUID me = context.principal().userId();
        ViewedSchedule viewed;
        try {
            viewed = viewSchedule.view(me, input.ref("schedule"));
        } catch (ScheduleNotFoundException hidden) {
            return ToolOutput.note("not_proposed", "NOT_FOUND");
        }
        // 성격은 주인의 종류에 있다 — 보는 사람이 주인이어도 같은 값을 읽는다(일정 상세는 주인에게 이 칸을 싣지 않는다).
        String type = scheduleMembers
                .ownerCategoryTypesOf(List.of(viewed.schedule().id()))
                .get(viewed.schedule().id());
        if (type == null || !CHECKABLE.contains(type)) {
            return ToolOutput.note("not_proposed", "NOT_A_TODO_OR_CHALLENGE");
        }
        if (!viewed.access().role().canCheck()) {
            return ToolOutput.note("not_proposed", "CANNOT_CHECK");
        }
        LocalDate day =
                ProposalDesk.dayOf(input.text("date"), "date").orElseGet(() -> LocalDate.now(timezones.timezoneOf(me)));
        boolean undo = input.bool("undo").orElse(false);
        // 이미 원하는 상태인 회차는 카드를 내밀지 않는다(누르면 아무것도 바뀌지 않는다). 함께하는 챌린지는 사람마다라 누를 때 본다.
        Optional<Boolean> done = checkOccurrence.doneOn(
                viewed.access().ownerId(), viewed.schedule().id(), day, timezones.timezoneOf(me));
        if (done.isPresent() && done.get() != undo) {
            return ToolOutput.note("not_proposed", undo ? "NOT_DONE_THAT_DAY" : "ALREADY_DONE_THAT_DAY");
        }
        String title =
                viewed.schedule().title() == null ? "" : viewed.schedule().title();
        ObjectNode payload = json.createObjectNode()
                .put("schedule", viewed.schedule().id().toString())
                .put("date", day.toString())
                .put("undo", undo);
        payload.putObject("shown")
                .put("scheduleId", viewed.schedule().id().toString())
                .put("title", title)
                .put("date", day.toString())
                .put("undo", undo);
        String summary = "‘" + ActionCards.clipped(title) + "’ " + day.getMonthValue() + "/" + day.getDayOfMonth()
                + (undo ? " 완료를 풀어요" : " 완료로 체크해요");
        return ActionCards.offer(actions.get(), context, KIND, payload, summary);
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID scheduleId = UUID.fromString(payload.path("schedule").asText());
        LocalDate day = LocalDate.parse(payload.path("date").asText());
        ZoneId zone = timezones.timezoneOf(userId);
        if (payload.path("undo").asBoolean()) {
            editSharedSchedule.check(
                    userId, scheduleId, ownerId -> checkOccurrence.uncheck(ownerId, scheduleId, day, zone, userId));
        } else {
            editSharedSchedule.check(
                    userId, scheduleId, ownerId -> checkOccurrence.check(ownerId, scheduleId, day, zone, userId));
        }
        return Optional.empty();
    }
}
