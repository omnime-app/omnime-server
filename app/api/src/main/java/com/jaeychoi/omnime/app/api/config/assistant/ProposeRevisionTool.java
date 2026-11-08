package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.LunarTableFit;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

import lombok.RequiredArgsConstructor;

/**
 * 아직 기다리는 새 일정 카드를 고쳐 말한 것("아니 4시로", "장소는 홍대로") — 그 카드를 고친 새 카드를 내고 옛 카드는 고쳐진 것으로 접는다.
 * 카드는 이 대화에서 내준 참조(p1)로만 가리킨다 — 남의 카드는 {@code not_proposed}다. 이미 넣은 카드면 실패만 돌려주지 않고 까닭과 그
 * 카드가 만든 일정을 돌려준다({@link SettledCards}) — 모델은 그 일정으로 {@code propose_update}를 부른다.
 */
@RequiredArgsConstructor
public final class ProposeRevisionTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_revision",
            "Revise a new-schedule card that is still waiting for the user's confirmation (a proposal ref from earlier). "
                    + "Give only what changes. For a schedule already on the calendar use propose_update instead.",
            List.of(
                    ToolParam.ref("proposal", AssistantKinds.PROPOSAL, "the waiting card"),
                    ToolParam.optionalText("new_title", "new title"),
                    ToolParam.optionalText("new_start", "new start, 2026-11-04T19:00"),
                    ToolParam.optionalText("new_end", "new end, 2026-11-04T20:00"),
                    ToolParam.optionalText(
                            "new_date",
                            "move to this day, keeping the time (YYYY-MM-DD, or a lunar date as said: 음력 9월 21일)"),
                    ToolParam.optionalText("new_time", "move to this time on the same day (HH:mm)"),
                    ToolParam.optionalText("new_location", "new place"),
                    ToolParam.integer("confidence", "0-100")),
            "카드 고치는 중");

    private final ScheduleInterpretationService interpretation;
    private final ProposalDesk desk;
    private final ObjectMapper json;
    private final SettledCards settled;
    private final Clock clock;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<ToolOutput> notWaiting = settled.outcomeOf(context, input.ref("proposal"), "not_proposed");
        if (notWaiting.isPresent()) {
            return notWaiting.get();
        }
        // 새 일정이 아닌 카드(바꾸기·하위 작업·코스·취소·참여 답)는 고친 값 전체로 같은 도구를 다시 부르면 서버가 앞 카드를 접는다 —
        // 바뀌는 칸만 얹는 고치기는 새 일정 초안에만 있다.
        Optional<ProposalType> type =
                interpretation.pendingTypeOf(context.principal().userId(), input.ref("proposal"));
        if (type.isPresent() && type.get() != ProposalType.CREATE) {
            return new ToolOutput(
                    List.of(),
                    Map.of(
                            "not_proposed",
                            "PROPOSE_AGAIN_IN_FULL",
                            "card_type",
                            type.get().name()));
        }
        ZoneId zone = desk.zoneOf(context);
        ObjectNode change =
                json.createObjectNode().put("action", "UPDATE").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode changes = change.putObject("changes");
        input.text("new_title").ifPresent(title -> changes.put("newTitle", title));
        LocalDate today = LocalDate.now(clock.withZone(zone));
        boolean lunarStart = ProposalDesk.putLunarDate(input.text("new_start"), "new_start", today, changes);
        input.text("new_start")
                .filter(start -> !lunarStart)
                .ifPresent(start -> changes.put(
                        "startAt", ProposalDesk.timeOf(start, zone, "new_start").toString()));
        input.text("new_end")
                .ifPresent(end -> changes.put(
                        "endAt", ProposalDesk.timeOf(end, zone, "new_end").toString()));
        if (!ProposalDesk.putLunarDate(input.text("new_date"), "new_date", today, changes)) {
            ProposalDesk.dayOf(input.text("new_date"), "new_date")
                    .ifPresent(day -> changes.put("date", day.toString()));
        }
        input.text("new_time")
                .ifPresent(time -> changes.put("timeOfDay", timeOf(time).toString()));
        input.text("new_location").ifPresent(location -> changes.put("location", location));
        if (changes.isEmpty()) {
            throw ToolRejectedException.invalidInput("say at least one thing to change");
        }
        ScheduleProposal revised;
        try {
            revised = interpretation.reviseForAgent(
                    context.principal().userId(),
                    input.ref("proposal"),
                    change,
                    context.original(),
                    "agent:" + context.agentKey(),
                    "agent",
                    LunarTableFit.INSTANCE);
        } catch (NoScheduleFoundException nothing) {
            return ToolOutput.note("not_proposed", nothing.reason().name());
        }
        context.trail().produced(AssistantKinds.PROPOSAL, revised.id());
        return ToolOutput.of(List.of(ProposalDesk.entityOf(revised, zone)));
    }

    private static LocalTime timeOf(String value) {
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException wrong) {
            throw ToolRejectedException.invalidInput("new_time must look like 16:00");
        }
    }
}
