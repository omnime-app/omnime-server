package com.jaeychoi.omnime.infrastructure.ai;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;

@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class AiConfiguration {

    @Bean
    AiGateway aiGateway(RestClient.Builder builder, AiProperties properties) {
        OpenAiCompatibleClient primary = new OpenAiCompatibleClient(builder, properties.openrouter(), "OpenRouter");
        OpenAiCompatibleClient fallback = new OpenAiCompatibleClient(builder, properties.openai(), "OpenAI");
        return new FallbackAiGateway(primary, fallback, properties.openai().isEnabled());
    }

    /**
     * 임베딩만 제공자를 거치지 않는다. 관문이 걸러 내려는 것이 잡담인데 그 잡담을 판정하겠다고 전부
     * 외부로 보내면, 저장하지 않기로 한 이유가 통째로 무너진다.
     */
    @Bean
    EmbeddingGateway embeddingGateway(AiProperties properties) {
        return new LocalEmbeddingGateway(properties.embedding());
    }

    /**
     * 기동 직후에 모델을 미리 올린다. 게이트웨이가 아니라 별도 빈인 이유는 <b>준비하는 일과 판정하는
     * 일이 다른 관심사</b>이고, 끄고 켜는 스위치가 게이트웨이 안에 있으면 그것을 쓰는 모든 자리가
     * 그 스위치를 알게 되기 때문이다.
     */
    @Bean
    EmbeddingWarmUp embeddingWarmUp(EmbeddingGateway embeddingGateway, AiProperties properties) {
        return new EmbeddingWarmUp(embeddingGateway, properties.embedding().warmUpOnStartOrDefault());
    }
}
