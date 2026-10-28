package com.jaeychoi.omnime.app.api.config.support;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;
import com.jaeychoi.omnime.domain.support.triage.CaseTriager;
import com.jaeychoi.omnime.domain.support.triage.InquiryTriage;
import com.jaeychoi.omnime.domain.support.triage.ReportTriage;

import lombok.RequiredArgsConstructor;

/**
 * 분류 에이전트를 돌린다. 신원은 건에서만 만든다(문의한·신고한 사람, {@link AgentChannel#SUPPORT}). 대화 id는 건 id다 — 도구가 이것으로
 * 대상을 찾으므로 모델은 다른 건을 가리킬 길이 없다. 앞 대화는 싣지 않는다(건마다 따로).
 *
 * <p>결과는 제출 도구가 {@link TriageInbox}에 둔 것만 받는다. 모델이 말로 낸 글은 버린다.
 */
@RequiredArgsConstructor
public final class AgentCaseTriager implements CaseTriager {

    private final AgentRunner runner;
    private final TriageInbox inbox;
    private final CaseDetails details;

    @Override
    public Optional<InquiryTriage> triageInquiry(SupportCase supportCase) {
        Optional<CaseDetails.Inquiry> inquiry = supportCase.inquiryId().flatMap(details::inquiry);
        if (inquiry.isEmpty()) {
            return Optional.empty();
        }
        String text = "사용자가 고른 종류: " + inquiry.get().category() + "\n제목: "
                + inquiry.get().title() + "\n내용:\n" + inquiry.get().content();
        run(supportCase, text, true);
        return inbox.take(supportCase.id(), InquiryTriage.class);
    }

    @Override
    public Optional<ReportTriage> triageReport(SupportCase supportCase) {
        Optional<CaseDetails.Report> report = supportCase.target().flatMap(details::report);
        if (report.isEmpty()) {
            return Optional.empty();
        }
        String text = "신고 대상 종류: " + supportCase.target().orElseThrow().type() + "\n사유별 신고 수: "
                + report.get().reasons() + "\n신고한 사람 수: " + report.get().reporters();
        run(supportCase, text, false);
        return inbox.take(supportCase.id(), ReportTriage.class);
    }

    private void run(SupportCase supportCase, String text, boolean inquiry) {
        inbox.clear(supportCase.id());
        ToolContext context = ToolContext.root(
                AgentPrincipal.of(supportCase.ownerId(), AgentChannel.SUPPORT),
                supportCase.id(),
                (inquiry ? SupportAgents.INQUIRY : SupportAgents.REPORT).key());
        runner.run(inquiry ? SupportAgents.INQUIRY : SupportAgents.REPORT, context, List.of(), text);
    }
}
