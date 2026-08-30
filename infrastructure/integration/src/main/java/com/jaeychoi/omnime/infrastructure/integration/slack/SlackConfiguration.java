package com.jaeychoi.omnime.infrastructure.integration.slack;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.message.InboundEventGateway;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;

/**
 * Slack 어댑터의 조립. 제공자 하나의 빈은 그 제공자의 패키지가 만든다 — 공통 설정 클래스가 모든
 * 제공자를 알고 있으면 제공자를 붙일 때마다 공통 파일이 바뀌고, 그 파일을 고치는 순간 다른 제공자의
 * 배선까지 같은 변경에 들어온다.
 *
 * <p>그렇게 나눠 두면 어댑터 클래스를 package-private으로 유지할 수 있다. 도메인 포트 타입만 밖으로
 * 나가고 구현은 이 패키지 안에 머문다.
 *
 * <p>Slack은 앱 단위로 구독하므로 {@code MessageSubscriptionGateway}가 함께 오지 않는다 — 방마다
 * 등록할 것이 없고, 등록하는 어댑터가 없다는 사실 자체가 맞는 동작이다.
 */
@Configuration
class SlackConfiguration {

    @Bean
    InboundEventGateway slackInboundEventGateway(IntegrationProperties properties, ObjectMapper objectMapper) {
        return new SlackInboundEventGateway(properties, objectMapper, Clock.systemUTC());
    }
}
