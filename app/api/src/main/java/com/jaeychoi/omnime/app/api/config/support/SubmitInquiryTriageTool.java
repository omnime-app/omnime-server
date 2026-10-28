package com.jaeychoi.omnime.app.api.config.support;

import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.triage.InquiryTriage;

import lombok.RequiredArgsConstructor;

/** 문의 분류를 낸다. 글 조각은 여기서 그대로 받고, 틀과 검사는 받은 뒤에 코드가 한다. */
@RequiredArgsConstructor
final class SubmitInquiryTriageTool implements AgentTool {

    static final String NAME = "submit_inquiry_triage";

    private static final ToolSpec SPEC = new ToolSpec(
            NAME,
            "Submit your triage of this inquiry. Call exactly once.",
            List.of(
                    ToolParam.text(
                            "topic",
                            "One of HOW_TO, MY_STATUS, BUG, SUGGESTION, COMPLAINT, PAYMENT, ACCOUNT, PRIVACY, OTHERS_DATA, UNKNOWN"),
                    ToolParam.integer(
                            "confidence", "0-100: how sure you are that the answer below fully resolves the inquiry"),
                    ToolParam.text("ops_reason", "One short line for the operator: why this topic, what you checked"),
                    ToolParam.text(
                            "empathy",
                            "Korean, formal (합쇼체), one or two sentences acknowledging the problem. No questions"),
                    ToolParam.text(
                            "answer",
                            "Korean, formal (합쇼체), the resolution or answer. Only facts from the help text or the tool results. No questions"),
                    ToolParam.text(
                            "closing",
                            "Korean phrase that fills: 감사합니다. ___ Omnime가 될 수 있도록 노력하겠습니다. e.g. 더 쉽게 쓰실 수 있는")),
            "분류 내는 중");

    private final TriageInbox inbox;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        inbox.put(
                context.conversationId(),
                new InquiryTriage(
                        CaseTopic.parse(input.requireText("topic")),
                        input.integer("confidence").orElse(0L).intValue(),
                        input.requireText("ops_reason"),
                        input.requireText("empathy"),
                        input.requireText("answer"),
                        input.requireText("closing")));
        return new ToolOutput(List.of(), Map.of("received", true));
    }
}
