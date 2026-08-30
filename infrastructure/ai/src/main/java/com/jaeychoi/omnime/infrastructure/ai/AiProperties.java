package com.jaeychoi.omnime.infrastructure.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai")
public record AiProperties(String primary, Provider openrouter, Provider openai) {
    public record Provider(String baseUrl, String apiKey, String model, Boolean enabled, Integer maxOutputTokens) {

        /**
         * 요청에 실을 출력 상한. <b>쓰는 양이 아니라 예약하는 양이다.</b> 보내지 않으면 제공자가 모델
         * 최대치(수만 토큰)로 잡고 그만큼의 잔액을 미리 확보하려 든다. 실제로 OpenRouter가
         * "65536토큰을 요청했는데 25000만큼만 감당할 수 있다"며 402로 거절했다. 일정 하나를 JSON으로
         * 뽑는 데 필요한 양은 그 근처도 아니다.
         */
        private static final int DEFAULT_MAX_OUTPUT_TOKENS = 1024;

        public boolean isEnabled() {
            return enabled == null || enabled;
        }

        public int maxOutputTokensOrDefault() {
            return maxOutputTokens == null || maxOutputTokens <= 0 ? DEFAULT_MAX_OUTPUT_TOKENS : maxOutputTokens;
        }
    }
}
