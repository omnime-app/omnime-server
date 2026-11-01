package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Clock;

import com.jaeychoi.omnime.domain.assistant.AgentCatalog;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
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
 * 모델 부르기마다 사용량 장부(ai_usage_records)에 한 줄. 에이전트는 요청 하나에 여러 번 부르므로 반복마다 남는다 — 요청 하나의
 * 실제 비용은 그 줄들의 합이다. 지시문 판은 그 에이전트가 쓰는 지시문의 판이다 — 에이전트 이름이 아니라 정의의 지시문 열쇠로 찾는다(읽기
 * 전용 안내처럼 지시문을 나눠 쓰는 에이전트가 있다). 사람이 보내지 않은 길(메신저)은 자동 호출로 적는다. 에이전트와 턴도 함께 적어
 * 비용을 에이전트별·턴별로 가른다.
 */
@RequiredArgsConstructor
public final class RecordingAgentModel implements AgentModel {
    private final AgentModel delegate;
    private final AiUsageLedger ledger;
    private final RegistryAgentPrompts prompts;
    private final AgentCatalog agents;
    private final Clock clock;

    @Override
    public AgentModelReply next(AgentModelRequest request) {
        AgentModelReply reply = delegate.next(request);
        AgentUsage usage = reply.usage();
        ledger.record(new AiUsageEntry(
                new AiCaller(
                        request.principal().userId(),
                        prompts.versionOf(agents.require(request.agentKey()).promptKey()),
                        request.principal().channel() == AgentChannel.MESSENGER,
                        request.agentKey(),
                        request.turnId()),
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
