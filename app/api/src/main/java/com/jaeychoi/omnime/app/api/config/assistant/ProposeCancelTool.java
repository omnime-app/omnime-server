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

/**
 * 고르고 난 일정을 취소하자는 제안. 자동 모드에서 확신이 0.95를 넘으면 바로 지운다(2026-10-29) — 지운 일정은 "지웠어요" 카드와 제안
 * 되돌리기(7일)로 남는다. 메신저에서 온 취소·여러 건·"전부"·반복 계열은 묻는다.
 */
@RequiredArgsConstructor
public final class ProposeCancelTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_cancel",
            "Propose cancelling a schedule found earlier. Applied right away only when the user's settings allow it and"
                    + " you are sure; otherwise the user confirms it on a card.",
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
