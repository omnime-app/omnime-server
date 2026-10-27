package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

import lombok.RequiredArgsConstructor;

/** 새 일정 제안. 자동화 설정에 따라 바로 들어가거나 AI Inbox에서 확인을 기다린다. */
@RequiredArgsConstructor
public final class ProposeCreateTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_create",
            "Propose a new schedule. It may be added at once or wait for the user's confirmation, by the user's settings.",
            List.of(
                    ToolParam.text("title", "short title"),
                    ToolParam.text("start", "2026-11-04T19:00, or 2026-11-04 for an all-day schedule"),
                    ToolParam.optionalText("end", "same format as start"),
                    ToolParam.optionalText("location", "place"),
                    ToolParam.optionalText("kind", "PLAIN, TODO, CHALLENGE, ANNIVERSARY, or ITINERARY (default PLAIN)"),
                    ToolParam.optionalText("repeat", "NONE, DAILY, WEEKLY, MONTHLY, or YEARLY"),
                    ToolParam.texts("steps", "sub-tasks for a TODO"),
                    ToolParam.integer("confidence", "0-100, how sure you are this is what the user wants")),
            "일정 제안 만드는 중");

    private final ProposalDesk desk;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        ZoneId zone = desk.zoneOf(context);
        String start = input.requireText("start");
        ObjectNode event =
                json.createObjectNode().put("action", "CREATE").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode schedule = event.putObject("schedule");
        schedule.put("title", input.requireText("title"));
        schedule.put("startAt", ProposalDesk.timeOf(start, zone, "start").toString());
        input.text("end")
                .ifPresent(end -> schedule.put(
                        "endAt", ProposalDesk.timeOf(end, zone, "end").toString()));
        schedule.put("allDay", start.length() <= 10);
        input.text("location").ifPresent(location -> schedule.put("location", location));
        input.text("kind").ifPresent(kind -> schedule.put("kind", kind));
        input.text("repeat").ifPresent(repeat -> schedule.put("recurrence", repeat));
        List<String> steps = input.texts("steps");
        if (!steps.isEmpty()) {
            steps.forEach(schedule.putArray("steps")::add);
        }
        return desk.propose(context, event, Optional.empty(), Optional.empty(), false);
    }
}
