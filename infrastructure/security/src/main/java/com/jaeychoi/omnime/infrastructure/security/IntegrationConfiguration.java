package com.jaeychoi.omnime.infrastructure.security;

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
import com.jaeychoi.omnime.domain.integration.SecretCipher;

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
     * Slack 수신 어댑터. {@code ReceiveIntegrationMessage}가 {@code ObjectProvider}로 주워 가므로 이
     * 빈을 더하는 것이 배선의 전부다.
     *
     * <p>{@code MessageSubscriptionGateway}는 함께 오지 않는다. Slack은 앱 단위로 구독하므로 방마다
     * 등록할 것이 없고, 아무것도 등록하지 않는 기본 구현이 그대로 맞는 동작이다.
     */
    @Bean
    InboundEventGateway slackInboundEventGateway(IntegrationProperties properties, ObjectMapper objectMapper) {
        return new SlackInboundEventGateway(properties, objectMapper, Clock.systemUTC());
    }
}
