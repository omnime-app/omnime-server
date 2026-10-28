package com.jaeychoi.omnime.app.api.config.support;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.admin.report.AdminReportRepository;
import com.jaeychoi.omnime.domain.admin.report.AdminUserModeration;
import com.jaeychoi.omnime.domain.admin.report.ReportRef;
import com.jaeychoi.omnime.domain.admin.report.UserModerationCounts;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.decide.CaseRecipients;

import lombok.RequiredArgsConstructor;

/** 이 건 대상의 책임자가 받은 신고·차단 수. 수만 — 누가 신고했는지·무엇이었는지는 싣지 않는다. 입력 칸이 없다. */
@RequiredArgsConstructor
final class GetSubjectHistoryTool implements AgentTool {

    static final String NAME = "get_subject_history";

    private static final ToolSpec SPEC = new ToolSpec(
            NAME,
            "How many reports and blocks the person responsible for this target has received (counts only). No input.",
            List.of(),
            "이력 보는 중");

    private final SupportCases cases;
    private final CaseRecipients recipients;
    private final AdminReportRepository reports;
    private final UserModerationCounts counts;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<ReportRef> report = cases.find(context.conversationId())
                .flatMap(SupportCase::target)
                .flatMap(recipients::anyPendingReport)
                .flatMap(reports::find);
        if (report.isEmpty()) {
            return ToolOutput.note("found", false);
        }
        AdminUserModeration history = counts.of(report.get().subjectUserId());
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("reports_received", history.reportsReceived());
        notes.put("reports_pending", history.reportsPending());
        notes.put("blocked_by", history.blockedBy());
        return new ToolOutput(List.of(), notes);
    }
}
