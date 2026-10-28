package com.jaeychoi.omnime.app.api.config.support;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.admin.report.AdminReportOriginal;
import com.jaeychoi.omnime.domain.admin.report.AdminReportRepository;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.decide.CaseRecipients;
import com.jaeychoi.omnime.domain.support.ops.OpsMasking;

import lombok.RequiredArgsConstructor;

/**
 * 이 건의 신고된 칸(이름·제목·설명·메모·장소). 입력 칸이 없다 — 어느 대상인지는 대화 id(= 건 id)로 서버가 찾는다. 모델이 다른 대상을 가리킬
 * 길이 없다. 신고된 칸만 싣고, 그 사람의 다른 일정·모임은 보지 않는다.
 */
@RequiredArgsConstructor
final class GetReportedContentTool implements AgentTool {

    static final String NAME = "get_reported_content";

    private static final ToolSpec SPEC = new ToolSpec(
            NAME,
            "The reported fields of the target in this report (names, titles, descriptions). No input.",
            List.of(),
            "신고된 글 보는 중");

    private final SupportCases cases;
    private final CaseRecipients recipients;
    private final AdminReportRepository reports;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<AdminReportOriginal> original = cases.find(context.conversationId())
                .flatMap(SupportCase::target)
                .flatMap(recipients::anyPendingReport)
                .flatMap(reports::original);
        if (original.isEmpty()) {
            return ToolOutput.note("found", false);
        }
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("target_type", original.get().targetType());
        original.get().fields().forEach((name, value) -> notes.put(name, OpsMasking.mask(value)));
        notes.put("target_deleted", original.get().targetDeleted());
        return new ToolOutput(List.of(), notes);
    }
}
