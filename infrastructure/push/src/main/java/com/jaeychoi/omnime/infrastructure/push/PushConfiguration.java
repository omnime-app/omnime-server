package com.jaeychoi.omnime.infrastructure.push;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushGateway;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Configuration
@EnableConfigurationProperties(PushProperties.class)
public class PushConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    /**
     * 자격증명이 없으면 무동작 구현을 올린다. 예외를 던지면 푸시와 상관없는 모든 기능이 함께 기동에서
     * 죽는다 — 지금은 어떤 환경에도 APNs 키가 없다(유료 개발자 프로그램이 있어야 만들 수 있다).
     */
    @Bean
    PushGateway pushGateway(
            RestClient.Builder builder,
            PushProperties properties,
            DeviceTokenRepository deviceTokens,
            ObjectMapper json) {
        PushProperties.Apns apns = properties.apns();
        if (!apns.configured()) {
            log.warn("APNs is not configured ({}); push notifications will be dropped", apns);
            return new DisabledPushGateway();
        }
        ApnsProviderToken providerToken = new ApnsProviderToken(
                apns.privateKey(), apns.keyId(), apns.teamId(), apns.tokenRefreshInterval(), Clock.systemUTC(), json);
        return new ApnsPushGateway(apnsRestClient(builder), providerToken, apns.topic(), deviceTokens, json);
    }

    /**
     * APNs는 HTTP/2만 받는다. Spring이 기본으로 고르는 요청 팩터리는 클래스패스에 따라 HTTP/1.1로
     * 내려갈 수 있어, 여기서 JDK HttpClient를 HTTP/2로 고정해 명시한다.
     */
    private static RestClient apnsRestClient(RestClient.Builder builder) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_2)
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return builder.clone().requestFactory(requestFactory).build();
    }
}
