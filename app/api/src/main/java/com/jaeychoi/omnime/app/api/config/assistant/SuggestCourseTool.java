package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

import lombok.RequiredArgsConstructor;

/**
 * 분석한 여정에 곳을 더하자는 제안(COURSE). 이미 코스에 있는 곳은 빠지고, 여정이 아니면 남지 않는다 — 분석 길 규칙 그대로. 곳 하나는
 * "날짜|시각|이름|장소"로 받는다(빈 칸은 비워 둔다) — 묶인 칸을 받는 도구 모양이 없어서다.
 */
@RequiredArgsConstructor
public final class SuggestCourseTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "suggest_course",
            "Suggest adding stops to the analyzed trip (COURSE).",
            List.of(
                    ToolParam.texts(
                            "stops",
                            "each stop as day|time|name|place, e.g. 2026-11-07|12:30|돼지국밥|서면; leave unknown parts empty"),
                    ToolParam.integer("confidence", "0-100")),
            "코스 제안 만드는 중");

    private final AnalysisDesk desk;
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
        List<String> stops = input.texts("stops");
        if (stops.isEmpty()) {
            throw ToolRejectedException.invalidInput("give at least one stop");
        }
        ObjectNode suggestion =
                json.createObjectNode().put("type", "COURSE").put("confidence", ProposalDesk.confidenceOf(input));
        var add = suggestion.putObject("course").putArray("add");
        for (String line : stops) {
            String[] parts = line.split("\\|", -1);
            if (parts.length != 4 || parts[2].isBlank()) {
                throw ToolRejectedException.invalidInput("each stop must look like day|time|name|place with a name");
            }
            ObjectNode stop = add.addObject();
            if (!parts[0].isBlank()) {
                stop.put("day", parts[0].strip());
            }
            if (!parts[1].isBlank()) {
                stop.put("at", parts[1].strip());
            }
            stop.put("title", parts[2].strip());
            if (!parts[3].isBlank()) {
                stop.put("place", parts[3].strip());
            }
        }
        return desk.suggest(context, suggestion);
    }
}
