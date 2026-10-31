package com.jaeychoi.omnime.infrastructure.ai;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai")
public record AiProperties(
        Provider openrouter,
        Provider openai,
        Embedding embedding,
        Decisions decisions,
        /**
         * 에이전트마다 쓸 모델 목록과 답 최대 길이(열쇠는 에이전트 이름). <b>제공자 쪽 기본값으로 떨어지지 않는다</b> — 적은 에이전트는
         * 모델과 답 길이가 둘 다 있어야 기동하고, 적지 않은 에이전트를 부르면 실패한다(2026-10-28 사용자: 빠지면 말없이 다른 모델로 돌던 길을
         * 지운다). 모든 에이전트가 적혀 있는지는 조립({@code AgentModelSettings})이 기동에서 본다.
         */
        Map<String, Task> agents,
        /**
         * 에이전트 요청을 입력을 저장하지 않는 끝점으로만 보내는가(OpenRouter {@code provider.data_collection: deny}). 도구 결과에
         * 일정 내용이 실린다. 기본은 켬.
         */
        Boolean dataCollectionDenied) {

    /**
     * 에이전트 하나의 모델 설정. 모델 목록은 <b>주 제공자(OpenRouter)에만 쓴다</b> — 목록이 둘 이상이면 {@code models}로 보내 앞
     * 모델이 실패하면 OpenRouter가 다음으로 넘긴다(문서 <i>Model Fallbacks</i>). 보조 제공자(OpenAI 직접)는 자기 모델 하나다.
     *
     * @param maxOutputTokens 요청에 실을 출력 상한(추론 토큰 포함). <b>쓰는 양이 아니라 예약하는 양이다</b> — 보내지 않으면 제공자가 모델
     *     최대치로 잡고 그만큼의 잔액을 미리 확보하려 든다(OpenRouter가 402로 거절한 적이 있다). 보조 제공자도 같은 값을 쓴다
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
        agents = agents == null ? Map.of() : Map.copyOf(agents);
        agents.forEach((key, task) -> {
            if (task == null || task.models().isEmpty()) {
                throw new IllegalArgumentException("ai.agents." + key + ".models must not be empty");
            }
            if (task.maxOutputTokens() == null || task.maxOutputTokens() <= 0) {
                throw new IllegalArgumentException("ai.agents." + key + ".max-output-tokens must be positive");
            }
        });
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

    /** 이 에이전트의 모델 목록. 적지 않은 에이전트면 실패한다 — 다른 모델로 말없이 돌지 않는다. */
    public List<String> modelsForAgent(String agentKey) {
        return taskOf(agentKey).models();
    }

    public int maxOutputTokensForAgent(String agentKey) {
        return taskOf(agentKey).maxOutputTokens();
    }

    private Task taskOf(String agentKey) {
        Task agent = agents.get(agentKey);
        if (agent == null) {
            throw new IllegalStateException("no model settings for agent " + agentKey + " (ai.agents)");
        }
        return agent;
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
     * 선별에 쓰는 임베딩. 해석 모델과 따로 두는 이유는 부르는 자리도 고르는 기준도 다르기 때문이다 —
     * 해석은 품질로 고르고, 이쪽은 값싸고 빠른 것으로 고른다.
     *
     * <p>차원은 저장 컬럼({@code vector(384)})과 모델이 정한다 — 설정으로 두지 않는다(읽는 곳이 없던 칸을 2026-10-28에 지웠다).
     */
    public record Embedding(
            String model,
            String modelDir,
            String sourceRepository,
            String onnxFile,
            Integer maxTokens,
            Boolean warmUpOnStart) {

        /**
         * 자를 자리. 관문이 보는 것은 "일정 얘기인가"이고 그 답은 문장 앞부분에서 거의 정해진다. 길게
         * 잡으면 긴 공지 하나가 짧은 메시지 수십 건만큼의 연산을 쓴다.
         */
        private static final int DEFAULT_MAX_TOKENS = 256;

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

    /** @param model 보조 제공자(OpenAI 직접)가 쓰는 모델 하나. 주 제공자는 에이전트마다의 목록({@code ai.agents})을 쓴다 */
    public record Provider(
            String baseUrl,
            String apiKey,
            String model,
            Boolean enabled,
            String imageDetail,
            Duration connectTimeout,
            Duration readTimeout) {

        /** 연결까지. 제공자가 살아 있으면 1초 안에 닿는다 — 이보다 오래 걸리면 보조로 넘기는 편이 빠르다. */
        private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);

        /**
         * 답이 올 때까지 — 설정에 값이 없을 때만 쓴다. 실제 값은 {@code application-ai.yml}에 제공자마다 있다(주 40초·보조 20초).
         * <b>에이전트 실행 상한 뒤 마지막 부르기가 주·보조를 차례로 다 기다려도 잡의 실행 제한(120초) 안에 끝나야</b> 한다 — 넘으면
         * 워커가 잡을 죽은 것으로 보고 다시 줄 세워 같은 호출을 한 번 더 낸다({@code AgentLimits#DEFAULT_DURATION}).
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

        public String imageDetailOrDefault() {
            return imageDetail == null || imageDetail.isBlank() ? DEFAULT_IMAGE_DETAIL : imageDetail;
        }
    }
}
