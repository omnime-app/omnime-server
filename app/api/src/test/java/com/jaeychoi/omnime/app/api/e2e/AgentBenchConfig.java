package com.jaeychoi.omnime.app.api.e2e;

import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;
import com.jaeychoi.omnime.domain.interpretation.job.AssistantTurns;

/**
 * 정확도 실측의 갈림길 — 같은 요청을 에이전트 길과 옛 해석 길로 각각 돌린다. 운영의 에이전트를 그대로 감싸고, 옛 길이면 맡지 않는다고만
 * 답한다(해석 잡이 옛 길로 간다). 모델·도구·관문·제안 규칙은 모두 운영 빈이다.
 */
@TestConfiguration
class AgentBenchConfig {

    /** 지금 돌리는 길. 실측이 한 번에 한 경우씩 돌려 바꾼다. */
    static volatile boolean agentPath = true;

    /**
     * 마른 실측({@code omnime.bench.dry=true}) — 모델·Jev·해석 모델을 모두 대역으로 바꿔 돈을 쓰지 않고 장치만 돌려 본다. 판정 결과는
     * 뜻이 없다(대역은 문항을 읽지 않는다). 문항 차리기·요청·결과 읽기가 깨지지 않는지만 본다.
     */
    @Bean
    @Primary
    @ConditionalOnProperty(name = "omnime.bench.dry", havingValue = "true")
    AgentModel dryAgentModel() {
        return new CannedAgentModel();
    }

    @Bean
    @Primary
    @ConditionalOnProperty(name = "omnime.bench.dry", havingValue = "true")
    DecisionGateway dryDecisionGateway() {
        return request -> new Decision(
                Map.of(
                        "action", new Decision.Answer("NONE", 0.0, null),
                        "mixed", new Decision.Answer(null, 0, 0.0),
                        "relevant", new Decision.Answer(null, 0, 0.9)),
                "dry",
                AiUsage.unreported());
    }

    @Bean
    @Primary
    @ConditionalOnProperty(name = "omnime.bench.dry", havingValue = "true")
    AiGateway dryAiGateway() {
        return request -> new AiResponse(
                request.task() == AiTask.ROUTE
                        ? TeamIntegrationE2EConfig.ROUTED
                        : TeamIntegrationE2EConfig.CANNED_RESPONSE,
                "dry");
    }

    @Bean
    @Primary
    AssistantTurns benchAssistantTurns(@Qualifier("assistantTurns") AssistantTurns agents) {
        return job -> agentPath ? agents.answer(job) : Optional.empty();
    }
}
