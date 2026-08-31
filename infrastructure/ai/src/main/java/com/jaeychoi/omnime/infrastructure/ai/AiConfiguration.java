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
}
