package com.jaeychoi.omnime.app.api.e2e;

import java.util.Map;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;

/**
 * 정확도 실측의 설정. 평소에는 아무것도 바꾸지 않는다 — 모델·도구·관문·제안 규칙은 모두 운영 빈이다. 마른 실측일 때만 모델을 대역으로 바꾼다.
 */
@TestConfiguration
class AgentBenchConfig {

    /** 모든 모델 부르기에 발자국을 남긴다(대역이든 실제든). */
    @Bean
    static BeanPostProcessor tracingAgentModel() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof AgentModel model && !(bean instanceof AgentTraces)
                        ? new AgentTraces(model)
                        : bean;
            }
        };
    }

    /**
     * 마른 실측({@code omnime.bench.dry=true}) — 모델·Jev를 모두 대역으로 바꿔 돈을 쓰지 않고 장치만 돌려 본다. 판정 결과는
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
}
