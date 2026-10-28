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

/**
 * 할 일의 하위 작업을 바꾸자는 제안 — 더하기·이름 바꾸기·빼기·체크·체크 풀기. 줄은 이름으로 가리키고 서버가 맞춘다. 요금제 상한·넘친 줄을
 * 메모로 보내기는 해석 길 규칙 그대로다. 더하기만 있으면 옛 앱도 그리는 더하기 카드가 된다.
 */
@RequiredArgsConstructor
public final class ProposeStepsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_steps",
            "Propose changing the sub-tasks of a TODO schedule found earlier: add, rename, remove, tick off or untick.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the TODO schedule"),
                    ToolParam.texts("add", "sub-tasks to add"),
                    ToolParam.texts("rename", "each as old name=>new name"),
                    ToolParam.texts("remove", "names of sub-tasks to remove"),
                    ToolParam.texts("check", "names of sub-tasks the user finished"),
                    ToolParam.texts("uncheck", "names of sub-tasks to mark not done again"),
                    ToolParam.integer("confidence", "0-100")),
            "하위 작업 제안 만드는 중");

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
                json.createObjectNode().put("action", "STEPS").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode steps = event.putObject("stepChanges");
        for (String name : List.of("add", "remove", "check", "uncheck")) {
            List<String> lines = input.texts(name);
            if (!lines.isEmpty()) {
                lines.forEach(steps.putArray(name)::add);
            }
        }
        List<String> renames = input.texts("rename");
        if (!renames.isEmpty()) {
            var array = steps.putArray("rename");
            for (String line : renames) {
                String[] parts = line.split("=>", -1);
                if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
                    throw ToolRejectedException.invalidInput("each rename must look like old name=>new name");
                }
                array.addObject().put("from", parts[0].strip()).put("to", parts[1].strip());
            }
        }
        if (steps.isEmpty()) {
            throw ToolRejectedException.invalidInput("say at least one sub-task change");
        }
        return desk.propose(context, event, Optional.of(input.ref("schedule")), Optional.empty(), false);
    }
}
