package com.jaeychoi.omnime.app.api.config.support;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.triage.ReportTriage;

import lombok.RequiredArgsConstructor;

/** 신고 추천을 낸다. 사용자에게 갈 글 칸이 없다 — 신고자에게 가는 말은 정해진 틀로만 만든다. 실행은 사람이 [확인]을 눌러야 한다. */
@RequiredArgsConstructor
final class SubmitReportTriageTool implements AgentTool {

    static final String NAME = "submit_report_triage";

    private static final ToolSpec SPEC = new ToolSpec(
            NAME,
            "Submit your recommendation for this report. An operator decides; nothing happens until they press a button. Call exactly once.",
            List.of(
                    ToolParam.text("action", "One of SUSPEND_USER, HIDE_TEAM, NONE"),
                    ToolParam.optionalInteger("suspend_days", "Days of suspension when action is SUSPEND_USER"),
                    ToolParam.text(
                            "ops_reason",
                            "One or two short lines for the operator: what in the reported content supports this")),
            "추천 내는 중");

    private final TriageInbox inbox;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        ReportAction action;
        try {
            action = ReportAction.valueOf(input.requireText("action").strip());
        } catch (IllegalArgumentException unknown) {
            action = ReportAction.NONE;
        }
        Optional<Integer> days =
                input.integer("suspend_days").map(Long::intValue).filter(value -> value > 0);
        inbox.put(context.conversationId(), new ReportTriage(action, days, input.requireText("ops_reason")));
        return new ToolOutput(List.of(), Map.of("received", true));
    }
}
