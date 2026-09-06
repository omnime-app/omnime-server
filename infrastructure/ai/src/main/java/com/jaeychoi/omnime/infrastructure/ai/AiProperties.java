package com.jaeychoi.omnime.infrastructure.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai")
public record AiProperties(String primary, Provider openrouter, Provider openai, Embedding embedding) {

    /**
     * 선별에 쓰는 임베딩. 해석 모델과 따로 두는 이유는 부르는 자리도 고르는 기준도 다르기 때문이다 —
     * 해석은 품질로 고르고, 이쪽은 값싸고 빠른 것으로 고른다.
     *
     * <p>차원은 저장 컬럼이 {@code vector(1536)}으로 고정하고 있다. 다른 차원을 내는 모델로 바꾸면
     * 마이그레이션으로 컬럼을 함께 옮겨야 하므로, 클라이언트가 받은 벡터의 길이를 확인해 어긋나면
     * 조용히 틀린 값을 쓰는 대신 시끄럽게 실패한다.
     */
    public record Embedding(
            String model,
            String modelDir,
            String sourceRepository,
            String onnxFile,
            Integer dimensions,
            Integer maxTokens,
            Boolean warmUpOnStart) {

        private static final int DEFAULT_DIMENSIONS = 384;

        /**
         * 자를 자리. 관문이 보는 것은 "일정 얘기인가"이고 그 답은 문장 앞부분에서 거의 정해진다. 길게
         * 잡으면 긴 공지 하나가 짧은 메시지 수십 건만큼의 연산을 쓴다.
         */
        private static final int DEFAULT_MAX_TOKENS = 256;

        public int dimensionsOrDefault() {
            return dimensions == null || dimensions <= 0 ? DEFAULT_DIMENSIONS : dimensions;
        }

        public int maxTokensOrDefault() {
            return maxTokens == null || maxTokens <= 0 ? DEFAULT_MAX_TOKENS : maxTokens;
        }

        /**
         * 기동 직후에 모델을 미리 올려 둘지. <b>기본은 올린다.</b>
         *
         * <p>지연 로딩만 두면 그 값을 <b>사용자의 첫 요청이 낸다</b> — 배포 직후 첫 변경·취소가
         * 모델을 받고 세션을 만드느라 십수 초를 기다린다. 그 일을 아무도 기다리지 않는 시각으로
         * 옮기는 것이 이 값이다.
         *
         * <p>끄는 자리는 테스트다. 컨텍스트를 띄우는 것만으로 135MB를 받게 두면 CI가 그 값을 낸다.
         */
        public boolean warmUpOnStartOrDefault() {
            return warmUpOnStart == null || warmUpOnStart;
        }
    }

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
