package com.jaeychoi.omnime.app.api.config.support;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;
import com.jaeychoi.omnime.domain.support.triage.InquiryTriage;

import lombok.RequiredArgsConstructor;

/**
 * 답을 써야 하는 문의(쓰는 법·내 상태)에 문의 에이전트가 글 조각을 쓴다. 종류는 판단 모델이 이미 골랐다 — 여기서 받는 확신은 "도움말·도구 결과로
 * 답할 수 있었나"이고, 길 고르기({@link RoutedCaseTriager})가 판단 모델의 확률과 함께 낮은 쪽을 쓴다.
 *
 * <p>신원은 건에서만(문의한 사람, {@link AgentChannel#SUPPORT}), 대화 id는 건 id. 결과는 제출 도구가 {@link TriageInbox}에 둔 것만 받고 말로
 * 낸 글은 버린다.
 */
@RequiredArgsConstructor
public final class AgentInquiryWriter {

    private final AgentRunner runner;
    private final TriageInbox inbox;
    private final CaseDetails details;

    public Optional<InquiryTriage> write(SupportCase supportCase) {
        Optional<CaseDetails.Inquiry> inquiry = supportCase.inquiryId().flatMap(details::inquiry);
        if (inquiry.isEmpty()) {
            return Optional.empty();
        }
        String text = "사용자가 고른 종류: " + inquiry.get().category() + "\n제목: "
                + inquiry.get().title() + "\n내용:\n" + inquiry.get().content();
        inbox.clear(supportCase.id());
        ToolContext context = ToolContext.root(
                AgentPrincipal.of(supportCase.ownerId(), AgentChannel.SUPPORT),
                supportCase.id(),
                SupportAgents.INQUIRY.key());
        runner.run(SupportAgents.INQUIRY, context, List.of(), text);
        return inbox.take(supportCase.id(), InquiryTriage.class);
    }
}
