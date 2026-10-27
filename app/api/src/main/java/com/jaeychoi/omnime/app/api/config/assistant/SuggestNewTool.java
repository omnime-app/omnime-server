package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;

import lombok.RequiredArgsConstructor;

/** 분석한 일정의 말에서 나온 다른 일정(준비할 일, 다음 만남) 제안(NEW). 새 일정 만들기의 칸 그대로다. */
@RequiredArgsConstructor
public final class SuggestNewTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "suggest_new",
            "Suggest a different new item that the analyzed item's words call for (NEW).",
            List.of(
                    ToolParam.text("kind", "PLAIN, TODO, CHALLENGE, ANNIVERSARY or ITINERARY"),
                    ToolParam.text("title", "short title"),
                    ToolParam.optionalText("start", "2026-11-04T19:00, or 2026-11-04 for all day"),
                    ToolParam.optionalText("end", "same format as start"),
                    ToolParam.optionalText("due", "TODO only: deadline, 2026-11-03T18:00"),
                    ToolParam.optionalText("location", "place"),
                    ToolParam.texts("steps", "TODO only: sub-tasks"),
                    ToolParam.integer("confidence", "0-100")),
            "새 일정 제안 만드는 중");

    private final AnalysisDesk desk;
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
        ZoneId zone = timezones.timezoneOf(context.principal().userId());
        ObjectNode suggestion =
                json.createObjectNode().put("type", "NEW").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode item = suggestion.putObject("item");
        item.put("kind", input.requireText("kind"));
        item.put("title", input.requireText("title"));
        input.text("start").ifPresent(start -> {
            item.put("startAt", ProposalDesk.timeOf(start, zone, "start").toString());
            item.put("allDay", start.length() <= 10);
        });
        input.text("end")
                .ifPresent(end ->
                        item.put("endAt", ProposalDesk.timeOf(end, zone, "end").toString()));
        input.text("due")
                .ifPresent(due ->
                        item.put("dueAt", ProposalDesk.timeOf(due, zone, "due").toString()));
        input.text("location").ifPresent(location -> item.put("location", location));
        List<String> steps = input.texts("steps");
        if (!steps.isEmpty()) {
            steps.forEach(item.putArray("steps")::add);
        }
        return desk.suggest(context, suggestion);
    }
}
