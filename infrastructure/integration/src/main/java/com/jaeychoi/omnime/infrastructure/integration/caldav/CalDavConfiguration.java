package com.jaeychoi.omnime.infrastructure.integration.caldav;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.calendarimport.ExternalCalendarReader;

/**
 * CalDAV 어댑터의 조립.
 *
 * <p><b>HTTP 클라이언트를 {@code IntegrationHttpClients}로 만들지 않는다.</b> 그쪽은
 * {@code HttpURLConnection} 기반이라 {@code PROPFIND}·{@code REPORT} 같은 WebDAV 메서드를 보내지
 * 못한다(메서드 이름을 거절한다). 대신 JDK {@link HttpClient}를 쓰고, 그쪽이 지키는 것 — 연결·읽기
 * 타임아웃 — 을 여기서 같은 값으로 건다. 없으면 응답 없는 제공자가 요청 스레드를 무한정 붙든다.
 *
 * <p>재지정을 따라가지 않는다. 따라가면 Basic 자격을 실은 요청이 재지정이 가리키는 다른 호스트로 그대로
 * 나갈 수 있다. 시작 주소는 설정이 정하므로 재지정을 거칠 일이 없고, 오면 "닿지 않음"으로 끝난다.
 */
@Configuration
@EnableConfigurationProperties(CalDavProperties.class)
class CalDavConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    @Bean
    ExternalCalendarReader externalCalendarReader(RestClient.Builder builder, CalDavProperties properties) {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(client);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        // 원본 빌더를 건드리지 않는다. 부트가 만든 그 인스턴스는 이 모듈 밖에서도 주입된다.
        RestClient http = builder.clone().requestFactory(requestFactory).build();
        return new CalDavExternalCalendarReader(http, properties);
    }
}
