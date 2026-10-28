package com.jaeychoi.omnime.app.api.config.support;

import java.time.Clock;

import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.AgentUsage;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageEntry;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageLedger;

import lombok.RequiredArgsConstructor;

/**
 * 분류 에이전트의 모델 부르기를 사용량 장부에 남긴다. 문의한(신고한) 사람의 몫으로 적되 자동 호출로 표시한다 — 사람이 Omni에게 보낸
 * 요청이 아니므로 요청 횟수에는 들지 않고, 비용은 지시문 판({@code support-*})으로 가를 수 있다.
 */
@RequiredArgsConstructor
final class SupportUsageRecording implements AgentModel {

    private final AgentModel delegate;
    private final AiUsageLedger ledger;
    private final SupportPrompts prompts;
    private final Clock clock;

    @Override
    public AgentModelReply next(AgentModelRequest request) {
        AgentModelReply reply = delegate.next(request);
        if (request.principal().userId().equals(AgentAlertInvestigator.OPS)) {
            // 에러 알림 조사는 사람 몫이 아니다. 장부는 사용자 표를 가리키므로 적지 않는다.
            return reply;
        }
        AgentUsage usage = reply.usage();
        String promptKey = request.agentKey().equals(SupportAgents.REPORT.key())
                ? SupportAgents.REPORT.promptKey()
                : request.agentKey().equals(SupportAgents.INVESTIGATE.key())
                        ? SupportAgents.INVESTIGATE.promptKey()
                        : SupportAgents.INQUIRY.promptKey();
        ledger.record(new AiUsageEntry(
                new AiCaller(request.principal().userId(), prompts.versionOf(promptKey), true),
                reply.model(),
                new AiUsage(
                        usage.promptTokens(),
                        usage.completionTokens(),
                        usage.cachedTokens(),
                        0,
                        usage.costKnown(),
                        usage.cost()),
                clock.instant()));
        return reply;
    }
}
