package com.jaeychoi.omnime.app.api.config.support;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.investigate.CaseInvestigator;
import com.jaeychoi.omnime.domain.support.investigate.SubmittedInvestigation;
import com.jaeychoi.omnime.domain.support.investigate.UserGuidance;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;

import lombok.RequiredArgsConstructor;

/**
 * 조사 에이전트를 돌린다. 신원과 범위는 건에서만 — 문의한 사람, 문의 무렵. 대화 id는 건 id다. 결과는 제출 도구로만 받고, 근거 장부는
 * 서버가 붙인다. 문의만 조사한다(신고는 신고된 글이 근거다).
 */
@RequiredArgsConstructor
public final class AgentCaseInvestigator implements CaseInvestigator {

    private final AgentRunner runner;
    private final TriageInbox inbox;
    private final EvidenceLedger ledger;
    private final CaseDetails details;
    private final SupportDecisions decisions;

    /** 근거가 있어도 문의의 문제와 맞지 않는 안내는 뺀다(판단 모델에 묻는다). */
    private SubmittedInvestigation fitted(SubmittedInvestigation submitted, String text, SupportCase supportCase) {
        if (submitted.guidance() == UserGuidance.NONE || decisions == null) {
            return submitted;
        }
        boolean fits;
        try {
            fits = decisions.guidanceFits(text, submitted.guidance(), supportCase.ownerId());
        } catch (RuntimeException failure) {
            fits = false;
        }
        return fits
                ? submitted
                : new SubmittedInvestigation(
                        submitted.findings(), submitted.gaps(), UserGuidance.NONE, List.of(), submitted.evidence());
    }

    @Override
    public Optional<SubmittedInvestigation> investigate(SupportCase supportCase) {
        if (supportCase.kind() != CaseKind.INQUIRY) {
            return Optional.empty();
        }
        Optional<CaseDetails.Inquiry> inquiry = supportCase.inquiryId().flatMap(details::inquiry);
        if (inquiry.isEmpty()) {
            return Optional.empty();
        }
        inbox.clear(supportCase.id());
        ledger.clear(supportCase.id());
        String text =
                "문의 제목: " + inquiry.get().title() + "\n문의 내용:\n" + inquiry.get().content();
        ToolContext context = ToolContext.root(
                AgentPrincipal.of(supportCase.ownerId(), AgentChannel.SUPPORT),
                supportCase.id(),
                SupportAgents.INVESTIGATE.key());
        try {
            runner.run(SupportAgents.INVESTIGATE, context, List.of(), text);
            return inbox.take(supportCase.id(), SubmittedInvestigation.class)
                    .map(submitted -> fitted(submitted, text, supportCase));
        } finally {
            ledger.clear(supportCase.id());
        }
    }
}
