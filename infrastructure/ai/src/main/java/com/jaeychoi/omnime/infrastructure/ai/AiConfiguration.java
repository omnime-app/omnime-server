package com.jaeychoi.omnime.infrastructure.ai;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;

@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class AiConfiguration {

    @Bean
    AiGateway aiGateway(RestClient.Builder builder, AiProperties properties) {
        OpenAiCompatibleClient primary = new OpenAiCompatibleClient(builder, properties.openrouter(), "OpenRouter");
        OpenAiCompatibleClient fallback = new OpenAiCompatibleClient(builder, properties.openai(), "OpenAI");
        return new FallbackAiGateway(primary, fallback, properties.openai().isEnabled());
    }
}
