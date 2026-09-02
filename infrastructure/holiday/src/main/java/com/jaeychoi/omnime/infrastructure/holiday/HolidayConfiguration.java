package com.jaeychoi.omnime.infrastructure.holiday;

import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.holiday.HolidayCalendarSource;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Configuration
@EnableConfigurationProperties(HolidayProperties.class)
public class HolidayConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    /**
     * 서비스 키가 없으면 무동작 구현을 올린다. 기동에서 죽이지 않는 이유는 공휴일이 없어도 나머지 앱이
     * 멀쩡히 돌아야 하기 때문이다 — 지금은 어느 환경에도 키가 없고, 그 상태에서 앱이 받는 것은
     * 마이그레이션이 심어 둔 양력 고정 공휴일이다.
     */
    @Bean
    HolidayCalendarSource holidayCalendarSource(RestClient.Builder builder, HolidayProperties properties) {
        HolidayProperties.Kasi kasi = properties.kasi();
        if (!kasi.configured()) {
            log.warn("KASI is not configured ({}); only the seeded solar holidays will be served", kasi);
            return new DisabledHolidayCalendarSource();
        }
        return new KasiHolidayCalendarSource(restClient(builder), kasi.baseUrl(), kasi.serviceKey(), kasi.maxRows());
    }

    /**
     * 타임아웃을 명시한다. 이 호출은 주기 작업 안에서 일어나 아무도 기다리고 있지 않고, 기본값 없는
     * 클라이언트는 제공자가 응답을 붙들면 워커 스레드를 그대로 붙들어 둔다.
     */
    private static RestClient restClient(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return builder.clone().requestFactory(requestFactory).build();
    }
}
