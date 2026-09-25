package com.jaeychoi.omnime.infrastructure.integration.band;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.poll.RoomPostReader;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationHttpClients;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;

/**
 * 네이버 밴드 어댑터의 조립. 밴드는 새 글을 알려 주는 푸시가 없어 수신 어댑터({@code InboundEventGateway})도
 * 구독 어댑터도 없다 — 대신 글을 읽는 {@link RoomPostReader}가 있고, 이것이 있다는 사실이 곧 "주기적으로 읽는
 * 제공자"라는 뜻이다({@code PollDueRooms}가 이 빈들을 모은다).
 *
 * <p>밴드가 꺼져 있어도(자격 증명 전) 빈은 만든다. 연동이 없으니 읽을 방도 없다.
 *
 * <p>토큰을 쿼리에 싣는 파라미터 이름은 OAuth 블록의 방언을 따른다 — 계정·밴드 목록 조회와 같은 값이어야 한다.
 */
@Configuration
@EnableConfigurationProperties(BandPostsProperties.class)
class BandConfiguration {

    @Bean
    RoomPostReader bandPostReader(
            RestClient.Builder builder, IntegrationProperties properties, BandPostsProperties posts) {
        // provider()는 꺼진 제공자에게 예외를 던진다. 밴드가 꺼진 배포에서도 서버는 떠야 하므로 블록을 직접 읽는다 —
        // 꺼져 있으면 연동이 없어 이 어댑터가 불릴 일도 없다.
        IntegrationProperties.Provider band = properties.oauth().get(HttpBandPostReader.PROVIDER_KEY);
        String parameter = band == null ? null : band.dialect().accessTokenParameter();
        return new HttpBandPostReader(
                IntegrationHttpClients.create(builder), posts, parameter == null ? "access_token" : parameter);
    }
}
