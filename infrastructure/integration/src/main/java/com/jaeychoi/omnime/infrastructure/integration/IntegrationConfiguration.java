package com.jaeychoi.omnime.infrastructure.integration;

import java.security.SecureRandom;
import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.AuthorizationStateGenerator;
import com.jaeychoi.omnime.domain.integration.InboundEventGateway;
import com.jaeychoi.omnime.domain.integration.IntegrationAccountLookup;
import com.jaeychoi.omnime.domain.integration.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.IntegrationRoomLookup;
import com.jaeychoi.omnime.domain.integration.MessageSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.SecretCipher;
import com.jaeychoi.omnime.infrastructure.integration.slack.SlackInboundEventGateway;
import com.jaeychoi.omnime.infrastructure.integration.webex.WebexInboundEventGateway;
import com.jaeychoi.omnime.infrastructure.integration.webex.WebexMessageSubscriptionGateway;

@Configuration
@EnableConfigurationProperties(IntegrationProperties.class)
public class IntegrationConfiguration {

    /**
     * 제공자가 하나라도 켜져 있으면 토큰이 저장될 수 있다는 뜻이다. 그때 키가 없거나 길이가 맞지 않으면
     * 여기서 기동이 멈춘다 — 평문으로 물러나 계속 뜨는 쪽이 훨씬 나쁘다.
     */
    @Bean
    SecretCipher integrationSecretCipher(IntegrationProperties properties) {
        return new AesGcmSecretCipher(properties.encryptionKey(), properties.hasEnabledProvider(), new SecureRandom());
    }

    @Bean
    AuthorizationStateGenerator authorizationStateGenerator() {
        return new SecureRandomAuthorizationStateGenerator(new SecureRandom());
    }

    @Bean
    IntegrationOAuthGateway integrationOAuthGateway(RestClient.Builder builder, IntegrationProperties properties) {
        return new HttpIntegrationOAuthGateway(builder.build(), properties);
    }

    @Bean
    IntegrationAccountLookup integrationAccountLookup(RestClient.Builder builder, IntegrationProperties properties) {
        return new HttpIntegrationAccountLookup(builder.build(), properties);
    }

    @Bean
    IntegrationRoomLookup integrationRoomLookup(RestClient.Builder builder, IntegrationProperties properties) {
        return new HttpIntegrationRoomLookup(builder.build(), properties);
    }

    /**
     * 수신과 등록이 짝이다. 검증에 쓸 비밀값을 만들어 넘기는 쪽과 그것으로 서명을 확인하는 쪽이 같은
     * 제공자를 봐야 하므로, 하나만 올리면 등록은 되는데 들어온 이벤트가 전부 검증에서 떨어진다.
     */
    @Bean
    InboundEventGateway webexInboundEventGateway(
            RestClient.Builder builder,
            IntegrationProperties properties,
            MessageSubscriptionRepository subscriptions,
            ObjectMapper objectMapper) {
        return new WebexInboundEventGateway(
                builder.build(), properties, subscriptions, objectMapper, Clock.systemUTC());
    }

    @Bean
    MessageSubscriptionGateway webexMessageSubscriptionGateway(
            RestClient.Builder builder, IntegrationProperties properties) {
        return new WebexMessageSubscriptionGateway(builder.build(), properties, new SecureRandom());
    }

    /**
     * Slack 수신 어댑터. Slack은 앱 단위로 구독하므로 {@code MessageSubscriptionGateway}가 함께 오지
     * 않는다 — 방마다 등록할 것이 없고, 등록하는 어댑터가 없다는 사실 자체가 맞는 동작이다.
     */
    @Bean
    InboundEventGateway slackInboundEventGateway(IntegrationProperties properties, ObjectMapper objectMapper) {
        return new SlackInboundEventGateway(properties, objectMapper, Clock.systemUTC());
    }
}
