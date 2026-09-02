package com.jaeychoi.omnime.infrastructure.integration;

import java.security.SecureRandom;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationStateGenerator;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncSecretGenerator;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccountLookup;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomLookup;

/**
 * 제공자를 가리지 않는 연동 빈만 여기 남는다. OAuth 흐름·계정 조회·방 목록은 제공자 차이를 클래스가
 * 아니라 {@link IntegrationProperties}의 블록으로 흡수하므로 구현이 하나뿐이고, 그래서 조립도 한 곳이다.
 *
 * <p>제공자 하나에만 해당하는 빈은 여기가 아니라 그 제공자의 패키지가 만든다({@code slack} /
 * {@code webex} / {@code discord}의 {@code *Configuration}). 제공자를 붙일 때 공통 파일을 건드리지
 * 않는 것이 이 구조의 목적이고, 그렇게 나눠야 어댑터 클래스를 package-private으로 유지할 수 있다.
 *
 * <p>HTTP 클라이언트는 {@link IntegrationHttpClients}로만 만든다. 부트가 주는 빌더에는 타임아웃이
 * 없어서, 직접 {@code build()}를 부르면 응답 없는 제공자가 요청 스레드를 무한정 붙든다.
 *
 * <p>{@code integration.*} 바인딩은 여기 한 곳에서 켠다. 제공자별 설정 클래스가 각자
 * {@code @EnableConfigurationProperties(IntegrationProperties.class)}를 달면 같은 바인딩이 여러 번
 * 선언되고, 그중 하나를 지우는 날 어느 것이 바인딩을 들고 있었는지 아무도 모른다.
 */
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

    /** 제공자와 무관한 값이다 — 계정에 붙지 캘린더 제공자에 붙지 않는다. */
    @Bean
    CalendarSyncSecretGenerator calendarSyncSecretGenerator() {
        return new SecureRandomCalendarSyncSecretGenerator(new SecureRandom());
    }

    @Bean
    IntegrationOAuthGateway integrationOAuthGateway(RestClient.Builder builder, IntegrationProperties properties) {
        return new HttpIntegrationOAuthGateway(IntegrationHttpClients.create(builder), properties);
    }

    @Bean
    IntegrationAccountLookup integrationAccountLookup(RestClient.Builder builder, IntegrationProperties properties) {
        return new HttpIntegrationAccountLookup(IntegrationHttpClients.create(builder), properties);
    }

    @Bean
    IntegrationRoomLookup integrationRoomLookup(RestClient.Builder builder, IntegrationProperties properties) {
        return new HttpIntegrationRoomLookup(IntegrationHttpClients.create(builder), properties);
    }
}
