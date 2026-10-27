package com.jaeychoi.omnime.infrastructure.ai;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;

@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class AiConfiguration {

    @Bean
    AiGateway aiGateway(RestClient.Builder builder, AiProperties properties) {
        OpenAiCompatibleClient primary = new OpenAiCompatibleClient(
                withTimeouts(builder, properties.openrouter()),
                properties.openrouter(),
                "OpenRouter",
                task -> properties.modelsFor(task, properties.openrouter()),
                task -> properties.maxOutputTokensFor(task, properties.openrouter()));
        OpenAiCompatibleClient fallback =
                new OpenAiCompatibleClient(withTimeouts(builder, properties.openai()), properties.openai(), "OpenAI");
        return new FallbackAiGateway(primary, fallback, properties.openai().isEnabled());
    }

    /**
     * 에이전트의 모델 부르기. 해석 길과 같은 두 제공자·같은 시간 제한이고, 에이전트마다 모델 목록을 따로 둔다({@code ai.agents}).
     */
    @Bean
    AgentModel agentModel(RestClient.Builder builder, AiProperties properties, ObjectMapper json) {
        OpenAiCompatibleAgentModel primary = new OpenAiCompatibleAgentModel(
                withTimeouts(builder, properties.openrouter()),
                properties.openrouter(),
                "OpenRouter",
                agent -> properties.modelsForAgent(agent, properties.openrouter()),
                agent -> properties.maxOutputTokensForAgent(agent, properties.openrouter()),
                properties::reasoningEffortForAgent,
                properties.dataCollectionDenied(),
                json);
        OpenAiCompatibleAgentModel fallback = new OpenAiCompatibleAgentModel(
                withTimeouts(builder, properties.openai()),
                properties.openai(),
                "OpenAI",
                agent -> List.of(properties.openai().model()),
                agent -> properties.maxOutputTokensForAgent(agent, properties.openai()),
                properties::reasoningEffortForAgent,
                false,
                json);
        return new FallbackAgentModel(primary, fallback, properties.openai().isEnabled());
    }

    /**
     * 시간 제한을 건 빌더. 기본 클라이언트에는 제한이 없어, 제공자가 응답을 붙들면 해석 워커 스레드가 그대로
     * 멈춘다 — 워커는 한 스레드라 그동안 모든 사용자의 해석이 선다. 제한에 걸리면 연결 실패와 같이 다뤄져
     * 보조 제공자로 넘어간다.
     *
     * <p>공유 빌더를 복제해서 건다. 원본에 걸면 같은 빌더를 받는 다른 클라이언트까지 이 값을 갖게 된다.
     *
     * <p><b>JDK 클라이언트를 쓴다.</b> 다른 모듈이 쓰는 {@code SimpleClientHttpRequestFactory}는 읽기 제한에
     * 걸리면 시간 초과가 아니라 "응답을 읽지 못함"({@code RestClientException})으로 올라와, 연결 실패로 분류되지
     * 않는다(시험으로 확인). JDK 클라이언트는 시간 초과를 {@code ResourceAccessException}으로 올린다.
     */
    static RestClient.Builder withTimeouts(RestClient.Builder builder, AiProperties.Provider provider) {
        return withTimeouts(builder, provider.connectTimeoutOrDefault(), provider.readTimeoutOrDefault());
    }

    static RestClient.Builder withTimeouts(RestClient.Builder builder, Duration connectTimeout, Duration readTimeout) {
        HttpClient httpClient =
                HttpClient.newBuilder().connectTimeout(connectTimeout).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        return builder.clone().requestFactory(requestFactory);
    }

    /** 보기 고르기·예/아니오(Jev). OpenRouter 주소·열쇠, 시간 제한은 짧게({@link AiProperties.Decisions}). */
    @Bean
    DecisionGateway decisionGateway(RestClient.Builder builder, AiProperties properties) {
        AiProperties.Decisions decisions = properties.decisions();
        return new JevDecisionClient(
                withTimeouts(builder, decisions.connectTimeoutOrDefault(), decisions.readTimeoutOrDefault()),
                properties.openrouter(),
                decisions);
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
