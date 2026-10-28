package com.jaeychoi.omnime.app.api.e2e;

import java.net.URI;
import java.util.Map;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.jaeychoi.omnime.domain.asset.AssetNotFoundException;
import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.asset.AssetStatus;
import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationImage;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationImageResolver;

/**
 * 정확도 실측의 설정. 모델·도구·관문·제안 규칙은 모두 운영 빈이다. 사진 주소만 대역이다(시험에는 버킷이 없다). 마른 실측일 때만 모델도 대역으로
 * 바꾼다.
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
     * 사진 주소 — 운영과 같이 그 사람의 올리기를 마친 자산만 받되, 주소는 실측이 그린 사진({@link BenchPhotos})의 {@code data:} 주소다.
     */
    @Bean
    @Primary
    InterpretationImageResolver benchImageResolver(AssetRepository assets) {
        return (userId, objectKeys) -> objectKeys.stream()
                .map(objectKey -> assets.findByObjectKeyAndUserId(objectKey, userId)
                        .filter(asset -> asset.status() == AssetStatus.UPLOADED)
                        .orElseThrow(AssetNotFoundException::byObjectKey))
                .map(asset -> new InterpretationImage(asset.id(), URI.create(BenchPhotos.dataUrl(asset.objectKey()))))
                .toList();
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
