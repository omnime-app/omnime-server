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

/** 분석한 할 일에 하위 작업을 더하자는 제안. 자리가 없으면(꽉 참·더할 수 없는 일정) 남지 않는다 — 분석 길 규칙 그대로. */
@RequiredArgsConstructor
public final class SuggestStepsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "suggest_steps",
            "Suggest sub-tasks for the analyzed item (STEPS).",
            List.of(
                    ToolParam.texts("steps", "sub-tasks in order, a few words each"),
                    ToolParam.integer("confidence", "0-100")),
            "하위 작업 제안 만드는 중");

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
        List<String> steps = input.texts("steps");
        if (steps.isEmpty()) {
            throw ToolRejectedException.invalidInput("give at least one step");
        }
        ObjectNode suggestion =
                json.createObjectNode().put("type", "STEPS").put("confidence", ProposalDesk.confidenceOf(input));
        steps.forEach(suggestion.putArray("steps")::add);
        return desk.suggest(context, suggestion);
    }
}
