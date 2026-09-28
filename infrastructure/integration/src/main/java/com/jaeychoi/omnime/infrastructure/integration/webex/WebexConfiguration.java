package com.jaeychoi.omnime.infrastructure.integration.webex;

import java.security.SecureRandom;
import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.message.InboundEventGateway;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipGateway;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationHttpClients;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;

/**
 * Webex 어댑터의 조립. 제공자 하나의 빈은 그 제공자의 패키지가 만든다 — 공통 설정 클래스가 모든
 * 제공자를 알고 있으면 제공자를 붙일 때마다 공통 파일이 바뀌고, 그 파일을 고치는 순간 다른 제공자의
 * 배선까지 같은 변경에 들어온다.
 *
 * <p>수신과 등록이 짝이다. 검증에 쓸 비밀값을 만들어 넘기는 쪽과 그것으로 서명을 확인하는 쪽이 같은
 * 제공자를 봐야 하므로, 하나만 올리면 등록은 되는데 들어온 이벤트가 전부 검증에서 떨어진다. 둘이 한
 * 파일에 있으면 그 짝이 눈에 보인다.
 */
@Configuration
class WebexConfiguration {

    @Bean
    InboundEventGateway webexInboundEventGateway(
            RestClient.Builder builder,
            IntegrationProperties properties,
            MessageSubscriptionRepository subscriptions,
            ObjectMapper objectMapper) {
        return new WebexInboundEventGateway(
                IntegrationHttpClients.create(builder), properties, subscriptions, objectMapper, Clock.systemUTC());
    }

    /** 받는 사람이 지금도 그 방에 있는지 묻는다. 주소는 {@code integration.membership.webex-url}. */
    @Bean
    RoomMembershipGateway webexRoomMembershipGateway(
            RestClient.Builder builder, @Value("${integration.membership.webex-url}") String membershipUrl) {
        return new WebexRoomMembershipGateway(IntegrationHttpClients.create(builder), membershipUrl);
    }

    @Bean
    MessageSubscriptionGateway webexMessageSubscriptionGateway(
            RestClient.Builder builder, IntegrationProperties properties) {
        return new WebexMessageSubscriptionGateway(
                IntegrationHttpClients.create(builder), properties, new SecureRandom());
    }
}
