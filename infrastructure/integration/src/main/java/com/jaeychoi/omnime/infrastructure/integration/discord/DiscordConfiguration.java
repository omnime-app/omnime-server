package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.security.SecureRandom;
import java.time.Clock;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.message.InboundEventGateway;
import com.jaeychoi.omnime.domain.integration.message.ReceiveIntegrationMessage;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipGateway;
import com.jaeychoi.omnime.domain.integration.message.stream.InboundStreamStatus;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationHttpClients;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;

/**
 * Discord 어댑터의 조립. 제공자 하나의 빈은 그 제공자의 패키지가 만든다 — 공통 설정 클래스를 건드리지
 * 않고 제공자를 붙일 수 있어야 하고, 그렇게 해야 이 패키지의 클래스가 전부 package-private으로 남는다.
 *
 * <p>Discord는 다른 두 제공자와 달리 <b>수신 어댑터 하나로 끝나지 않는다.</b> 메시지를 주는 HTTP 웹훅이
 * 없어 봇이 Gateway WebSocket에 상시 접속해 있어야 하고, 그 연결을 유지하는 것이
 * {@link DiscordGatewayClient}다. 둘이 한 파일에서 조립되므로 어느 하나만 올라오는 일이 없다 — 어댑터만
 * 있으면 프레임을 넣어 줄 곳이 없고, 클라이언트만 있으면 프레임을 읽을 어댑터가 없다.
 *
 * <p>{@code MessageSubscriptionGateway}는 없다. 방마다 등록할 웹훅이 없고, 무엇을 받을지는 봇이 들어간
 * 길드와 intent가 정한다 — Slack과 같은 이유로 등록하는 어댑터가 없는 것 자체가 맞는 동작이다.
 */
@Configuration
@EnableConfigurationProperties(DiscordGatewayProperties.class)
class DiscordConfiguration {

    /** 클라이언트가 적고 운영 상태판이 읽는 연결 상태. 둘이 같은 것을 봐야 해서 설정이 하나를 들고 양쪽에 준다. */
    private final DiscordGatewayStatus gatewayStatus = new DiscordGatewayStatus(Clock.systemUTC());

    /** 운영 상태판의 워커 표가 30초마다 읽는다. 게이트웨이가 꺼져 있으면 {@code IDLE}로 남는다. */
    @Bean
    InboundStreamStatus discordGatewayStatus() {
        return gatewayStatus;
    }

    /**
     * {@code parse}가 읽은 본문을 {@code materialize}까지 나르는 자리. 어댑터와 클라이언트가 같은 것을
     * 봐야 한다 — 어댑터가 담고 클라이언트가 이벤트 하나가 끝날 때 비운다.
     */
    @Bean
    DiscordMessageBodies discordMessageBodies() {
        return new DiscordMessageBodies();
    }

    /**
     * 이 프로세스의 Gateway 연결에서 읽은 프레임이라는 표시. 클라이언트가 싣고 어댑터가 확인한다 —
     * 같은 수신 경로가 인증 없이 HTTP로도 열려 있어서, 이것이 없으면 길드 id를 아는 사람이 우리
     * 저장소에 아무 문장이나 넣을 수 있다({@link DiscordFrameOrigin}).
     */
    @Bean
    DiscordFrameOrigin discordFrameOrigin() {
        return new DiscordFrameOrigin(new SecureRandom());
    }

    /**
     * 받는 사람이 지금도 그 채널을 볼 수 있는지 묻는다. 주소는 API 바탕 주소
     * {@code integration.membership.discord-api-url} 하나이고 경로는 어댑터가 붙인다 — 부르는 곳이 셋이다.
     */
    @Bean
    RoomMembershipGateway discordRoomMembershipGateway(
            RestClient.Builder builder,
            IntegrationProperties properties,
            @Value("${integration.membership.discord-api-url}") String apiUrl) {
        return new DiscordRoomMembershipGateway(IntegrationHttpClients.create(builder), properties, apiUrl);
    }

    @Bean
    InboundEventGateway discordInboundEventGateway(
            ObjectMapper objectMapper, DiscordMessageBodies bodies, DiscordFrameOrigin origin) {
        return new DiscordInboundEventGateway(objectMapper, bodies, origin);
    }

    /**
     * 봇 토큰이 없거나 {@code integration.oauth.discord}가 꺼져 있으면 이 빈은 올라오되 아무것도 하지
     * 않는다. 빈을 조건부로 만들지 않는 이유는 그러면 왜 아무 일도 일어나지 않는지 말해 줄 곳이
     * 사라지기 때문이다 — 지금은 기동 로그가 "왜 놀고 있는지"를 한 줄로 말한다.
     */
    @Bean
    DiscordGatewayClient discordGatewayClient(
            IntegrationProperties properties,
            DiscordGatewayProperties gateway,
            ReceiveIntegrationMessage receiveIntegrationMessage,
            DiscordMessageBodies bodies,
            DiscordFrameOrigin origin,
            ObjectMapper objectMapper) {
        return new DiscordGatewayClient(
                properties, gateway, receiveIntegrationMessage, bodies, origin, objectMapper, gatewayStatus);
    }
}
