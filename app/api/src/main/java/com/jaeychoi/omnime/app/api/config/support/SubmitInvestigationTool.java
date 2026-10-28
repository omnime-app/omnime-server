package com.jaeychoi.omnime.app.api.config.support;

import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.support.investigate.SubmittedInvestigation;
import com.jaeychoi.omnime.domain.support.investigate.UserGuidance;

import lombok.RequiredArgsConstructor;

/** 조사 결과를 낸다. 근거 장부는 서버가 붙인다 — 모델이 낸 근거 번호는 그 장부와 맞춰진 뒤에만 쓰인다. */
@RequiredArgsConstructor
final class SubmitInvestigationTool implements AgentTool {

    static final String NAME = "submit_investigation";

    private static final ToolSpec SPEC = new ToolSpec(
            NAME,
            "Submit what the evidence shows. Call exactly once.",
            List.of(
                    ToolParam.texts(
                            "findings",
                            "Each item starts with the evidence ids that show it, like [e1,e3] then one Korean sentence. Only what the evidence shows; no guesses"),
                    ToolParam.texts("gaps", "Korean sentences: what you could not confirm from the evidence"),
                    ToolParam.text(
                            "guidance",
                            "One of RECONNECT_CALENDAR, RECONNECT_MESSENGER, CHECK_NOTIFICATIONS, UPDATE_APP, NONE"),
                    ToolParam.texts("guidance_evidence", "Evidence ids that show the guidance applies, like e2")),
            "조사 결과 내는 중");

    private final TriageInbox inbox;
    private final EvidenceLedger ledger;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        inbox.put(
                context.conversationId(),
                new SubmittedInvestigation(
                        input.texts("findings"),
                        input.texts("gaps"),
                        UserGuidance.parse(input.requireText("guidance")),
                        input.texts("guidance_evidence"),
                        ledger.take(context.conversationId())));
        return new ToolOutput(List.of(), Map.of("received", true));
    }
}
