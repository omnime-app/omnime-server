package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
 * 여정의 코스를 바꾸자는 제안 — 곳 더하기·바꾸기·빼기. 해석 길의 코스 고치기({@code COURSE})와 같은 모양이라 반영 규칙(기간 밖의 날, 이름으로
 * 곳 맞추기)도 그대로다. 지금까지는 ✦ 분석에서만 코스를 더할 수 있었다.
 */
@RequiredArgsConstructor
public final class ProposeCourseTool implements AgentTool {
    private static final String STOP_FORMAT =
            "day|time|name|place, e.g. 2026-11-07|12:30|돼지국밥|서면; leave unknown parts empty";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_course",
            "Propose changing the stops of a trip (ITINERARY) found earlier: add, change or remove stops.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the trip"),
                    ToolParam.texts("add", "stops to add, each as " + STOP_FORMAT),
                    ToolParam.texts("change", "each as stop name=>" + STOP_FORMAT + " (only the parts that change)"),
                    ToolParam.texts("remove", "names of stops to remove"),
                    ToolParam.integer("confidence", "0-100")),
            "코스 제안 만드는 중");

    private final ProposalDesk desk;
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
        ObjectNode event =
                json.createObjectNode().put("action", "COURSE").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode course = event.putObject("courseChanges");
        List<String> add = input.texts("add");
        if (!add.isEmpty()) {
            ArrayNode stops = course.putArray("add");
            add.forEach(line -> stops.add(stopOf(line, true)));
        }
        List<String> change = input.texts("change");
        if (!change.isEmpty()) {
            ArrayNode changes = course.putArray("change");
            for (String line : change) {
                String[] parts = line.split("=>", -1);
                if (parts.length != 2 || parts[0].isBlank()) {
                    throw ToolRejectedException.invalidInput("each change must look like stop name=>" + STOP_FORMAT);
                }
                ObjectNode item = changes.addObject();
                item.putObject("stop").put("title", parts[0].strip());
                item.set("set", stopOf(parts[1], false));
            }
        }
        List<String> remove = input.texts("remove");
        if (!remove.isEmpty()) {
            ArrayNode stops = course.putArray("remove");
            remove.stream().map(String::strip).filter(name -> !name.isEmpty()).forEach(name -> stops.addObject()
                    .put("title", name));
        }
        if (course.isEmpty()) {
            throw ToolRejectedException.invalidInput("say at least one stop to add, change or remove");
        }
        return desk.propose(context, event, Optional.of(input.ref("schedule")), Optional.empty(), false);
    }

    private ObjectNode stopOf(String line, boolean needsName) {
        String[] parts = line.split("\\|", -1);
        if (parts.length != 4) {
            throw ToolRejectedException.invalidInput("each stop must look like " + STOP_FORMAT);
        }
        if (needsName && parts[2].isBlank() && parts[3].isBlank()) {
            throw ToolRejectedException.invalidInput("a new stop needs a name or a place");
        }
        ObjectNode stop = json.createObjectNode();
        putIfGiven(stop, "day", parts[0]);
        putIfGiven(stop, "time", parts[1]);
        putIfGiven(stop, "title", parts[2]);
        putIfGiven(stop, "location", parts[3]);
        return stop;
    }

    private static void putIfGiven(ObjectNode stop, String field, String value) {
        if (!value.isBlank()) {
            stop.put(field, value.strip());
        }
    }
}
