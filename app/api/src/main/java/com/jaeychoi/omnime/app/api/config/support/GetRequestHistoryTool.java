package com.jaeychoi.omnime.app.api.config.support;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;

import lombok.RequiredArgsConstructor;

/** 이 건을 문의한 사람이 최근 7일 Omni에게 보낸 요청의 상태·실패 사유. 원문은 싣지 않는다. 입력 칸이 없다. */
@RequiredArgsConstructor
final class GetRequestHistoryTool implements AgentTool {

    static final String NAME = "get_request_history";
    static final Duration SPAN = Duration.ofDays(7);
    static final int MAX = 15;

    private static final ToolSpec SPEC = new ToolSpec(
            NAME,
            "Status and failure reason of this person's recent requests to the in-app assistant (no content). Each has an evidence id. No input.",
            List.of(),
            "요청 기록 보는 중");

    private final SupportCases cases;
    private final InterpretationJobRepository jobs;
    private final EvidenceLedger ledger;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<SupportCase> found = cases.find(context.conversationId());
        if (found.isEmpty()) {
            return ToolOutput.note("requests", 0);
        }
        SupportCase supportCase = found.get();
        List<InterpretationJob> recent = jobs.findConversationPage(
                supportCase.ownerId(), supportCase.createdAt().minus(SPAN), null, MAX);
        Map<String, Object> notes = new LinkedHashMap<>();
        for (InterpretationJob job : recent) {
            String text =
                    "request " + job.status() + (job.failureReason() == null ? "" : " reason=" + job.failureReason());
            notes.put(
                    ledger.register(context.conversationId(), "requests", Optional.ofNullable(job.createdAt()), text),
                    job.createdAt() + " " + text);
        }
        if (notes.isEmpty()) {
            notes.put("requests", 0);
        }
        return new ToolOutput(List.of(), notes);
    }
}
