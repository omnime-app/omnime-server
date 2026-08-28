package com.jaeychoi.omnime.infrastructure.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai")
public record AiProperties(String primary, Provider openrouter, Provider openai) {
    public record Provider(String baseUrl, String apiKey, String model, Boolean enabled) {
        public boolean isEnabled() {
            return enabled == null || enabled;
        }
    }
}
