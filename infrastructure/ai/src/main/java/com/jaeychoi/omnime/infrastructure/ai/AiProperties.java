package com.jaeychoi.omnime.infrastructure.ai;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;

@ConfigurationProperties(prefix = "ai")
public record AiProperties(
        String primary,
        Provider openrouter,
        Provider openai,
        Embedding embedding,
        Map<String, Task> tasks,
        Decisions decisions,
        /** 에이전트마다 쓸 모델 목록과 답 최대 길이(열쇠는 에이전트 이름). 없는 에이전트는 {@code openrouter.model} 하나다. */
        Map<String, Task> agents,
        /**
         * 에이전트 요청을 입력을 저장하지 않는 끝점으로만 보내는가(OpenRouter {@code provider.data_collection: deny}). 도구 결과에
         * 일정 내용이 실린다. 기본은 켬.
         */
        Boolean dataCollectionDenied) {

    /**
     * 지시문마다 쓸 모델 목록. <b>주 제공자(OpenRouter)에만 쓴다</b> — 목록이 둘 이상이면 {@code models}로 보내 앞 모델이
     * 실패하면 OpenRouter가 다음으로 넘긴다(문서 <i>Model Fallbacks</i>). 보조 제공자(OpenAI 직접)는 자기 모델 하나다.
     * 목록이 없는 지시문은 {@code openrouter.model} 하나를 쓴다.
     */
    /**
     * @param reasoningEffort 추론 수준(OpenRouter {@code reasoning.effort}: minimal·low·medium·high). 에이전트에만 쓴다. 적으면
     *     {@code temperature}를 보내지 않는다 — 추론이 늘 켜진 모델(GPT-6·Claude 5.5)은 받지 않는다. 비우면 지금처럼
     *     {@code temperature 0}이고 추론 설정은 보내지 않는다(꺼져 있던 생각을 켜는 모델이 있다)
     */
    public record Task(List<String> models, Integer maxOutputTokens, String reasoningEffort) {
        public Task {
            models = models == null
                    ? List.of()
                    : models.stream()
                            .filter(model -> model != null && !model.isBlank())
                            .map(String::strip)
                            .toList();
        }
    }

    public AiProperties {
        tasks = tasks == null ? Map.of() : Map.copyOf(tasks);
        agents = agents == null ? Map.of() : Map.copyOf(agents);
        dataCollectionDenied = dataCollectionDenied == null || dataCollectionDenied;
        decisions = decisions == null ? new Decisions(null, null, null) : decisions;
    }

    /**
     * 보기 고르기·예/아니오 모델(Jev). 주소와 열쇠는 OpenRouter 것을 그대로 쓴다 — 같은 청구다.
     *
     * <p>시간 제한이 짧다. 길을 고르는 일이라 늦으면 그냥 AI로 가르는 길로 가면 되고, 기다리는 동안 사용자는 답을 기다린다(시험 중간값
     * 0.44초, 가장 늦은 것 1.3초).
     */
    public record Decisions(String model, Duration connectTimeout, Duration readTimeout) {

        private static final String DEFAULT_MODEL = "typesafe/jev-1.13";
        private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
        private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(3);

        public String modelOrDefault() {
            return model == null || model.isBlank() ? DEFAULT_MODEL : model.strip();
        }

        public Duration connectTimeoutOrDefault() {
            return connectTimeout == null || connectTimeout.isZero() || connectTimeout.isNegative()
                    ? DEFAULT_CONNECT_TIMEOUT
                    : connectTimeout;
        }

        public Duration readTimeoutOrDefault() {
            return readTimeout == null || readTimeout.isZero() || readTimeout.isNegative()
                    ? DEFAULT_READ_TIMEOUT
                    : readTimeout;
        }
    }

    /** 이 에이전트의 모델 목록. 적지 않았으면 제공자의 모델 하나. */
    public List<String> modelsForAgent(String agentKey, Provider provider) {
        Task agent = agents.get(agentKey);
        return agent == null || agent.models().isEmpty() ? List.of(provider.model()) : agent.models();
    }

    public int maxOutputTokensForAgent(String agentKey, Provider provider) {
        Task agent = agents.get(agentKey);
        return agent == null || agent.maxOutputTokens() == null
                ? provider.maxOutputTokensOrDefault()
                : agent.maxOutputTokens();
    }

    public Optional<String> reasoningEffortForAgent(String agentKey) {
        Task agent = agents.get(agentKey);
        return agent == null
                        || agent.reasoningEffort() == null
                        || agent.reasoningEffort().isBlank()
                ? Optional.empty()
                : Optional.of(agent.reasoningEffort().strip());
    }

    /**
     * 이 지시문의 답 최대 길이. 지시문마다 답의 크기가 다르다 — 가르기는 조각 몇 개(200), 추가는 여정 코스까지 셋(800).
     * 적지 않았으면 제공자의 값.
     */
    public int maxOutputTokensFor(AiTask task, Provider provider) {
        Task configured = tasks.get(task.key());
        return configured == null || configured.maxOutputTokens() == null || configured.maxOutputTokens() <= 0
                ? provider.maxOutputTokensOrDefault()
                : configured.maxOutputTokens();
    }

    /** 이 지시문의 모델 목록. 적지 않았으면 제공자의 모델 하나. */
    public List<String> modelsFor(AiTask task, Provider provider) {
        Task configured = tasks.get(task.key());
        return configured == null || configured.models().isEmpty() ? List.of(provider.model()) : configured.models();
    }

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
            String baseUrl,
            String apiKey,
            String model,
            Boolean enabled,
            Integer maxOutputTokens,
            String imageDetail,
            Duration connectTimeout,
            Duration readTimeout) {

        /** 연결까지. 제공자가 살아 있으면 1초 안에 닿는다 — 이보다 오래 걸리면 보조로 넘기는 편이 빠르다. */
        private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);

        /**
         * 답이 올 때까지. <b>주 제공자와 보조 제공자가 차례로 다 기다려도 잡의 실행 제한(60초) 안에 끝나야</b>
         * 한다 — 20초씩이면 40초다. 넘으면 워커가 잡을 죽은 것으로 보고 다시 줄 세워 같은 호출을 한 번 더 낸다.
         * 사진을 읽는 가장 느린 호출도 실측 6.4초였다(2026-09-28).
         */
        private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(20);

        public Duration connectTimeoutOrDefault() {
            return connectTimeout == null || connectTimeout.isZero() || connectTimeout.isNegative()
                    ? DEFAULT_CONNECT_TIMEOUT
                    : connectTimeout;
        }

        public Duration readTimeoutOrDefault() {
            return readTimeout == null || readTimeout.isZero() || readTimeout.isNegative()
                    ? DEFAULT_READ_TIMEOUT
                    : readTimeout;
        }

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
