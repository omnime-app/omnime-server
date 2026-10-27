package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;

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

/** 할 일 일정에 하위 작업을 더하자는 제안. 요금제 상한·넘친 줄을 메모로 보내기는 해석 길 규칙 그대로다. */
@RequiredArgsConstructor
public final class ProposeStepsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_steps",
            "Propose adding sub-tasks to a TODO schedule found earlier.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the TODO schedule"),
                    ToolParam.texts("add", "sub-tasks to add"),
                    ToolParam.integer("confidence", "0-100")),
            "하위 작업 제안 만드는 중");

    private final ProposalDesk desk;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        List<String> add = input.texts("add");
        if (add.isEmpty()) {
            throw ToolRejectedException.invalidInput("add at least one sub-task");
        }
        ObjectNode event =
                json.createObjectNode().put("action", "STEPS").put("confidence", ProposalDesk.confidenceOf(input));
        add.forEach(event.putObject("stepChanges").putArray("add")::add);
        return desk.propose(context, event, Optional.of(input.ref("schedule")), Optional.empty(), false);
    }
}
