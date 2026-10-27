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
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

import lombok.RequiredArgsConstructor;

/** 고르고 난 일정을 취소하자는 제안. 취소는 자동 모드에서도 사람이 확인한다. */
@RequiredArgsConstructor
public final class ProposeCancelTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_cancel",
            "Propose cancelling a schedule found earlier. The user always confirms a cancellation.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule to cancel"),
                    ToolParam.optionalText(
                            "occurrence_date", "for a repeating schedule, which day's occurrence (YYYY-MM-DD)"),
                    ToolParam.flag("whole_series", "true to cancel every occurrence"),
                    ToolParam.integer("confidence", "0-100")),
            "취소 제안 만드는 중");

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
                json.createObjectNode().put("action", "CANCEL").put("confidence", ProposalDesk.confidenceOf(input));
        return desk.propose(
                context,
                event,
                Optional.of(input.ref("schedule")),
                ProposalDesk.dayOf(input.text("occurrence_date"), "occurrence_date"),
                input.bool("whole_series").orElse(false));
    }
}
