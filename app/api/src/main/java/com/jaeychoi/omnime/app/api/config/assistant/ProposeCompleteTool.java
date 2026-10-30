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
 *
 * <p>자동 모드에서 확신이 하한을 넘으면 카드 없이 바로 체크하고({@link AutoApply}), 되돌리기는 반대 체크다. 함께하는 사람이 있는
 * 일정(사람마다 체크하는 함께하는 챌린지는 빼고)은 언제나 카드다 — 한 사람의 체크가 모두의 완료다.
 */
@RequiredArgsConstructor
public final class ProposeCompleteTool implements AgentTool, ActionHandler {
    static final String KIND = "complete";
    private static final Set<String> CHECKABLE = Set.of("TODO", "CHALLENGE");

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_complete",
            "Tick off a TODO or CHALLENGE schedule as done for one day (or undo that). Applied right away when the"
                    + " user's settings allow it; otherwise the user confirms it on a card.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the TODO or CHALLENGE schedule"),
                    ToolParam.optionalText("date", "which day's occurrence, YYYY-MM-DD (default today)"),
                    ToolParam.flag("undo", "true to mark it not done again"),
                    AutoApply.CONFIDENCE),
            "완료 체크 준비 중");

    private final Supplier<PendingActions> actions;
    private final ViewSchedule viewSchedule;
    private final ScheduleMembers scheduleMembers;
    private final EditSharedSchedule editSharedSchedule;
    private final CheckOccurrence checkOccurrence;
    private final UserTimezoneResolver timezones;
    private final ObjectMapper json;
    private final AutoApply autoApply;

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
        ActionCards.entry(
                payload.putObject("shown")
                        .put("scheduleId", viewed.schedule().id().toString())
                        .put("title", title)
                        .put("date", day.toString())
                        .put("undo", undo),
                ActionCards.screen("schedule_detail")
                        .put("scheduleId", viewed.schedule().id().toString())
                        .put("date", day.toString()),
                null);
        String head = "‘" + ActionCards.clipped(title) + "’ " + day.getMonthValue() + "/" + day.getDayOfMonth();
        String summary = head + (undo ? " 완료를 풀어요" : " 완료로 체크해요");
        if (checksForOthers(viewed)) {
            return ActionCards.offer(actions.get(), context, KIND, payload, summary);
        }
        return autoApply.offer(
                actions.get(),
                context,
                KIND,
                payload,
                summary,
                head + (undo ? " 완료를 풀었어요" : " 완료로 체크했어요"),
                AutoApply.confidenceOf(input));
    }

    /**
     * 이 체크가 다른 사람의 완료도 바꾸는가 — 모임 일정, 함께하는 사람이 있는 일정, 남의 일정이면서 사람마다 체크하는 함께하는 챌린지가
     * 아니다(공유 할 일은 한 사람이 체크하면 모두 완료다). 그러면 확신과 상관없이 카드다 — 바로 하는 것은 나에게만 닿는 일이다.
     */
    private boolean checksForOthers(ViewedSchedule viewed) {
        boolean shared = viewed.memberCount() > 0
                || viewed.access().teamPlace().isPresent()
                || !viewed.access().isOwner();
        return shared
                && !checkOccurrence.perPerson(
                        viewed.access().ownerId(), viewed.schedule().id());
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        mark(userId, payload, !payload.path("undo").asBoolean());
        return Optional.empty();
    }

    /** 되돌리기는 반대 체크다 — 재료가 필요 없다. */
    @Override
    public Optional<JsonNode> undoOf(UUID userId, JsonNode payload) {
        return Optional.of(json.createObjectNode());
    }

    @Override
    public void undo(UUID userId, JsonNode payload, JsonNode undo, Optional<JsonNode> result) {
        mark(userId, payload, payload.path("undo").asBoolean());
    }

    private void mark(UUID userId, JsonNode payload, boolean done) {
        UUID scheduleId = UUID.fromString(payload.path("schedule").asText());
        LocalDate day = LocalDate.parse(payload.path("date").asText());
        ZoneId zone = timezones.timezoneOf(userId);
        if (!done) {
            editSharedSchedule.check(
                    userId, scheduleId, ownerId -> checkOccurrence.uncheck(ownerId, scheduleId, day, zone, userId));
        } else {
            editSharedSchedule.check(
                    userId, scheduleId, ownerId -> checkOccurrence.check(ownerId, scheduleId, day, zone, userId));
        }
    }
}
