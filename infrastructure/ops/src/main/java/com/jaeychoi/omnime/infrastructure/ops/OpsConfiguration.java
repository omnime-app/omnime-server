package com.jaeychoi.omnime.infrastructure.ops;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.support.investigate.LogArchive;
import com.jaeychoi.omnime.domain.support.ops.OpsChannel;
import com.jaeychoi.omnime.domain.support.ops.OpsInteractionGateway;

import lombok.extern.slf4j.Slf4j;

/**
 * 운영 채널 어댑터를 배선한다. 설정이 없으면 기동을 막지 않고 꺼진 구현을 올린다 — 운영 채널 없이도 나머지 앱은 돈다.
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(OpsProperties.class)
public class OpsConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    OpsChannel opsChannel(RestClient.Builder builder, OpsProperties properties) {
        if (!properties.canPost()) {
            log.warn("ops channel is not configured ({}); support cases will not be posted", properties);
            return new DisabledOps();
        }
        RestClient api = client(builder, properties)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bot " + properties.botToken())
                .build();
        return new DiscordOpsChannel(api, properties);
    }

    @Bean
    OpsInteractionGateway opsInteractionGateway(
            RestClient.Builder builder, OpsProperties properties, ObjectMapper json) {
        if (!properties.canVerify()) {
            return new DisabledOps();
        }
        // 뒤늦은 한 줄은 상호작용 토큰으로 부른다 — 봇 토큰을 싣지 않는다.
        return new DiscordInteractionGateway(
                new Ed25519Signatures(properties.publicKey(), Clock.systemUTC()),
                client(builder, properties).build(),
                json);
    }

    /** 이 서버의 로그 파일. 자리는 로깅 설정과 같다(LOG_DIR). */
    @Bean
    LogArchive logArchive(
            @org.springframework.beans.factory.annotation.Value("${logging.file.path:logs}") String dir,
            @org.springframework.beans.factory.annotation.Value("${spring.application.name:omnime}")
                    String application) {
        return new FileLogArchive(java.nio.file.Path.of(dir), application, java.time.ZoneId.systemDefault());
    }

    /**
     * JDK HttpClient로 보낸다. 상호작용의 뒤늦은 한 줄과 카드 고치기가 PATCH인데, {@code SimpleClientHttpRequestFactory}가 쓰는
     * HttpURLConnection은 PATCH를 보내지 못한다 — 운영에서 버튼을 누르면 "생각 중"이 끝나지 않았다(2026-10-29).
     */
    static RestClient.Builder client(RestClient.Builder builder, OpsProperties properties) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return builder.clone().baseUrl(properties.apiBaseUrl()).requestFactory(requestFactory);
    }
}
