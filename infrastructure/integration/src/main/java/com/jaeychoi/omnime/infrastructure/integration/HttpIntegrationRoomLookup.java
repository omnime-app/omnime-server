package com.jaeychoi.omnime.infrastructure.integration;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomLookup;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomsUnavailableException;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 저장된 액세스 토큰으로 제공자에게 대화방 목록을 묻는다.
 *
 * <p>주소는 설정이 소유한다. 페이지 크기 같은 제공자별 질의도 {@code rooms-url}의 쿼리에 넣어 두면
 * 제공자가 늘어도 이 클래스는 그대로다.
 *
 * <p>제공자는 둘로 갈린다. 대부분은 <b>계정</b>이 참여 중인 방을 사용자 토큰으로 준다(Webex·Slack).
 * 인가가 계정이 아니라 그 계정이 고른 공간에 걸리는 제공자는 다르다 — Discord 연동 하나는 봇이 들어간
 * 서버(길드) 하나이고, 방은 그 길드 안의 채널이다. 그런 제공자에게는 {@code channels-url} 하나만
 * 부른다. 어느 길드인지는 연동 행에 이미 있으므로 사용자가 속한 길드 목록을 먼저 물을 이유가 없다 —
 * 물으면 다른 서버의 채널까지 딸려 들어와서, 이름은 이 서버인데 내용은 아닌 목록이 나온다.
 *
 * <p>응답의 모양만 방언으로 나눈다. Webex는 배열을 {@code items}로, Slack은 {@code channels}로 감싼다.
 * 그 한 가지 외에는 요청도 실패 판정도 같으므로 제공자별 조회 클래스를 만들지 않는다.
 *
 * <p>채널 목록 요청은 <b>사용자 토큰이 아니라 앱의 봇 토큰</b>으로 간다 — 채널 목록을 여는 OAuth
 * 스코프가 문서의 스코프 표에 없고, 그 엔드포인트는 봇의 {@code VIEW_CHANNEL} 권한으로만 설명된다.
 *
 * <p>실패를 두 종류로 나눈다. 401·403은 이 토큰으로는 안 된다는 뜻이라 다시 시도해도 같은 답이고,
 * 나머지는 제공자 사정이다. 이걸 구분하지 않으면 제공자가 잠깐 흔들린 날 멀쩡한 연동이 전부 재동의
 * 상태로 떨어진다. 다만 그 판정은 <b>사용자 토큰으로 보내는 요청에만</b> 해당한다. 봇 토큰이 거절되는
 * 것은 우리 설정 문제이지 사용자가 동의를 거둔 것이 아니므로, 채널 요청의 실패는 절대 재동의로 읽지
 * 않는다.
 *
 * <p>토큰은 로그에 남기지 않는다. 남는 것은 제공자 키와 상태 코드뿐이다.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class HttpIntegrationRoomLookup implements IntegrationRoomLookup {

    private final RestClient restClient;
    private final IntegrationProperties properties;

    @Override
    public List<IntegrationRoom> lookup(IntegrationConnection connection) {
        String providerKey = connection.providerKey();
        IntegrationProperties.Provider provider = properties.provider(providerKey);
        if (provider.listsRoomsInsideTheInstallation()) {
            return channelsOf(providerKey, provider, connection.externalAccountId());
        }
        if (provider.roomsUrl() == null) {
            throw new IllegalStateException("integration.oauth." + providerKey + " has no rooms-url");
        }

        IntegrationRoomsResponse response;
        try {
            response = authorized(provider, connection.accessToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(IntegrationRoomsResponse.class);
        } catch (RestClientResponseException e) {
            throw failure(providerKey, e);
        } catch (RestClientException e) {
            if (provider.dialect().sendsAccessTokenInQuery()) {
                // 주소에 토큰이 있다. 원래 예외를 달면 그 메시지로 토큰이 로그에 찍힌다.
                throw new IntegrationRoomsUnavailableException(providerKey + " room endpoint could not be reached: "
                        + IntegrationTokenInQuery.redact(e.getMessage()));
            }
            throw new IntegrationRoomsUnavailableException(providerKey + " room endpoint could not be reached", e);
        }

        if (response == null) {
            throw new IntegrationRoomsUnavailableException(providerKey + " room endpoint answered with no body");
        }
        if (response.rejectsToken()) {
            // 밴드 문서가 10401을 "인증 실패; 토큰이 없거나 만료됨"으로 적었다. 확인한 코드만 재동의로 읽는다.
            throw new IntegrationAccessTokenRejectedException(
                    providerKey + " rejected the access token with " + response.error());
        }
        if (response.isFailure()) {
            // 상태 코드 대신 ok=false로 실패를 말하는 제공자. 어떤 오류 코드가 "토큰이 거절됐다"는
            // 뜻인지는 제공자마다 다르고, 확인하지 않은 코드를 재동의로 읽으면 멀쩡한 연동이 끊긴다.
            // 그런 제공자를 실제로 붙일 때 그 문서를 보고 나눈다.
            log.warn("{} room endpoint answered ok=false with {}", providerKey, response.error());
            throw new IntegrationRoomsUnavailableException(
                    providerKey + " room endpoint answered ok=false with " + response.error());
        }
        return response.toRooms();
    }

    /**
     * 이 연동이 가리키는 설치 대상 안의 채널. 요청은 언제나 한 번이다 — 길드 id가 연동 행에 있으므로
     * 사용자가 속한 길드를 전부 받아 그중 하나를 고르지 않는다.
     *
     * <p>이름에 길드 이름을 붙이지 않는다. 목록 전체가 이 연동의 것이고 연동은 이미 서버 이름으로
     * 불리므로, {@code 소마고치 / general}은 같은 말을 두 번 하는 것이다.
     *
     * <p>봇이 들어가 있지 않으면 403·404로 답한다. 봇이 없는 서버에는 우리가 읽을 수 있는 채널이 하나도
     * 없으므로 빈 목록이 정확한 답이다. 그 밖의 응답은 우리 쪽 문제(잘못된 봇 토큰이면 401)이거나 제공자
     * 사정이므로 그대로 올린다 — 어느 쪽도 사용자의 재동의로 풀리지 않는다.
     */
    private List<IntegrationRoom> channelsOf(
            String providerKey, IntegrationProperties.Provider provider, String installationId) {
        if (provider.botToken() == null || provider.botToken().isBlank()) {
            throw new IllegalStateException("integration.oauth." + providerKey + " has channels-url but no bot-token");
        }

        IntegrationRoomsResponse.Channel[] channels;
        try {
            channels = restClient
                    .get()
                    .uri(provider.channelsUrl(), Map.of("roomId", installationId))
                    .header(HttpHeaders.AUTHORIZATION, "Bot " + provider.botToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(IntegrationRoomsResponse.Channel[].class);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == HttpStatus.FORBIDDEN.value() || status == HttpStatus.NOT_FOUND.value()) {
                return List.of();
            }
            log.warn("{} channel endpoint answered {}", providerKey, status);
            throw new IntegrationRoomsUnavailableException(providerKey + " channel endpoint answered " + status, e);
        } catch (RestClientException e) {
            throw new IntegrationRoomsUnavailableException(providerKey + " channel endpoint could not be reached", e);
        }
        if (channels == null) {
            return List.of();
        }
        return Arrays.stream(channels)
                .filter(Objects::nonNull)
                .filter(IntegrationRoomsResponse.Channel::carriesMessages)
                .map(channel -> new IntegrationRoom(channel.id(), channel.name()))
                .toList();
    }

    /** 401·403만 재동의로 읽는다. 나머지는 제공자 사정이고 연동 상태를 건드릴 근거가 아니다. */
    /** 토큰을 헤더로 받는 제공자는 Bearer로, 쿼리로 받는 제공자(밴드)는 주소 뒤에 붙인다. */
    private RestClient.RequestHeadersSpec<?> authorized(IntegrationProperties.Provider provider, String accessToken) {
        IntegrationProperties.Dialect dialect = provider.dialect();
        if (dialect.sendsAccessTokenInQuery()) {
            return restClient
                    .get()
                    .uri(IntegrationTokenInQuery.withToken(
                            provider.roomsUrl(), dialect.accessTokenParameter(), accessToken));
        }
        return restClient.get().uri(provider.roomsUrl()).header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }

    private static RuntimeException failure(String providerKey, RestClientResponseException e) {
        HttpStatusCode status = e.getStatusCode();
        log.warn("{} room endpoint answered {}", providerKey, status.value());
        if (status.value() == HttpStatus.UNAUTHORIZED.value() || status.value() == HttpStatus.FORBIDDEN.value()) {
            return new IntegrationAccessTokenRejectedException(
                    providerKey + " rejected the access token with " + status.value(), e);
        }
        return new IntegrationRoomsUnavailableException(providerKey + " room endpoint answered " + status.value(), e);
    }
}
