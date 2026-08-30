package com.jaeychoi.omnime.infrastructure.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai")
public record AiProperties(String primary, Provider openrouter, Provider openai) {
    public record Provider(
            String baseUrl, String apiKey, String model, Boolean enabled, Integer maxOutputTokens, String imageDetail) {

        /**
         * 요청에 실을 출력 상한. <b>쓰는 양이 아니라 예약하는 양이다.</b> 보내지 않으면 제공자가 모델
         * 최대치(수만 토큰)로 잡고 그만큼의 잔액을 미리 확보하려 든다. 실제로 OpenRouter가
         * "65536토큰을 요청했는데 25000만큼만 감당할 수 있다"며 402로 거절했다. 일정 하나를 JSON으로
         * 뽑는 데 필요한 양은 그 근처도 아니다 — 우리가 받는 JSON은 200토큰이 못 된다.
         */
        private static final int DEFAULT_MAX_OUTPUT_TOKENS = 512;

        /**
         * 이미지를 모델에 얼마나 자세히 넣을지. 보내지 않으면 제공자가 {@code auto}로 보고, 휴대폰
         * 사진 한 장이 입력 765토큰쯤 든다. {@code low}는 해상도와 무관하게 85토큰 고정이다.
         *
         * <p>대가가 있다. {@code low}는 이미지를 512x512로 줄이므로 <b>작고 빽빽한 글씨는 놓칠 수
         * 있다.</b> 포스터 사진처럼 그런 입력이 실제로 문제가 되면 제공자별로 {@code high}로 올린다.
         */
        private static final String DEFAULT_IMAGE_DETAIL = "low";

        public boolean isEnabled() {
            return enabled == null || enabled;
        }

        public int maxOutputTokensOrDefault() {
            return maxOutputTokens == null || maxOutputTokens <= 0 ? DEFAULT_MAX_OUTPUT_TOKENS : maxOutputTokens;
        }

        public String imageDetailOrDefault() {
            return imageDetail == null || imageDetail.isBlank() ? DEFAULT_IMAGE_DETAIL : imageDetail;
        }
    }
}
