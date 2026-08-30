package com.jaeychoi.omnime.infrastructure.security;

import java.util.ArrayList;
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

import com.jaeychoi.omnime.domain.integration.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.IntegrationRoomLookup;
import com.jaeychoi.omnime.domain.integration.IntegrationRoomsUnavailableException;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 저장된 액세스 토큰으로 제공자에게 대화방 목록을 묻는다.
 *
 * <p>주소는 설정이 소유한다. 페이지 크기 같은 제공자별 질의도 {@code rooms-url}의 쿼리에 넣어 두면
 * 제공자가 늘어도 이 클래스는 그대로다.
 *
 * <p>응답의 모양만 방언으로 나눈다. Webex·Slack은 배열을 객체로 감싸지만 Discord
 * {@code /users/@me/guilds}는 최상위가 배열이라 같은 타입으로 읽히지 않는다. 그 한 가지 외에는
 * 요청도 실패 판정도 같으므로 제공자별 조회 클래스를 만들지 않는다.
 *
 * <p>{@code channels-url}을 채운 제공자는 한 단계가 더 있다. Discord에서 사용자 토큰으로 얻을 수 있는
 * 것은 서버(길드) 목록까지이고 메시지가 오가는 곳은 그 안의 채널이라, 길드마다 채널 목록을 한 번 더
 * 묻는다. 이 두 번째 요청은 <b>사용자 토큰이 아니라 앱의 봇 토큰</b>으로 간다 — 채널 목록을 여는 OAuth
 * 스코프가 문서의 스코프 표에 없고, 그 엔드포인트는 봇의 {@code VIEW_CHANNEL} 권한으로만 설명된다.
 *
 * <p>실패를 두 종류로 나눈다. 401·403은 이 토큰으로는 안 된다는 뜻이라 다시 시도해도 같은 답이고,
 * 나머지는 제공자 사정이다. 이걸 구분하지 않으면 제공자가 잠깐 흔들린 날 멀쩡한 연동이 전부 재동의
 * 상태로 떨어진다. 다만 그 판정은 <b>사용자 토큰으로 보내는 첫 번째 요청에만</b> 해당한다. 봇 토큰이
 * 거절되는 것은 우리 설정 문제이지 사용자가 동의를 거둔 것이 아니므로, 두 번째 요청의 실패는 절대
 * 재동의로 읽지 않는다.
 *
 * <p>토큰은 로그에 남기지 않는다. 남는 것은 제공자 키와 상태 코드뿐이다.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class HttpIntegrationRoomLookup implements IntegrationRoomLookup {

    private final RestClient restClient;
    private final IntegrationProperties properties;

    @Override
    public List<IntegrationRoom> lookup(String providerKey, String accessToken) {
        IntegrationProperties.Provider provider = properties.provider(providerKey);
        if (provider.roomsUrl() == null) {
            throw new IllegalStateException("integration.oauth." + providerKey + " has no rooms-url");
        }

        IntegrationRoomsResponse response;
        try {
            RestClient.ResponseSpec answer = restClient
                    .get()
                    .uri(provider.roomsUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve();
            response = provider.dialect().roomsInRootArray()
                    ? IntegrationRoomsResponse.ofRootArray(answer.body(IntegrationRoomsResponse.Room[].class))
                    : answer.body(IntegrationRoomsResponse.class);
        } catch (RestClientResponseException e) {
            throw failure(providerKey, e);
        } catch (RestClientException e) {
            throw new IntegrationRoomsUnavailableException(providerKey + " room endpoint could not be reached", e);
        }

        if (response == null) {
            throw new IntegrationRoomsUnavailableException(providerKey + " room endpoint answered with no body");
        }
        if (response.isFailure()) {
            // 상태 코드 대신 ok=false로 실패를 말하는 제공자. 어떤 오류 코드가 "토큰이 거절됐다"는
            // 뜻인지는 제공자마다 다르고, 확인하지 않은 코드를 재동의로 읽으면 멀쩡한 연동이 끊긴다.
            // 그런 제공자를 실제로 붙일 때 그 문서를 보고 나눈다.
            log.warn("{} room endpoint answered ok=false with {}", providerKey, response.error());
            throw new IntegrationRoomsUnavailableException(
                    providerKey + " room endpoint answered ok=false with " + response.error());
        }

        List<IntegrationRoom> rooms = response.toRooms();
        return provider.listsRoomsInsideRooms() ? channelsOf(providerKey, provider, rooms) : rooms;
    }

    /**
     * 위에서 얻은 항목마다 그 안의 채널을 묻는다. 요청 수는 사용자가 속한 길드 수만큼이고, 문서가
     * {@code /users/@me/guilds}의 기본값 200이 곧 비봇 사용자가 가입할 수 있는 최대치라고 못박으므로
     * 상한이 있다. 봇이 들어간 길드만 골라 물으려면 봇의 길드 목록이 필요한데, 그건 설치가 늘수록
     * 길어지고 페이징이 필요해져서 앱이 인기를 얻을수록 느려진다 — 사용자 쪽 상한이 더 낫다.
     *
     * <p>이름은 길드 이름을 앞에 붙인다. {@code general} 같은 이름은 서버마다 있어서, 채널 이름만으로는
     * 목록에서 무엇을 고르는지 알 수 없다.
     */
    private List<IntegrationRoom> channelsOf(
            String providerKey, IntegrationProperties.Provider provider, List<IntegrationRoom> parents) {
        if (provider.botToken() == null || provider.botToken().isBlank()) {
            throw new IllegalStateException("integration.oauth." + providerKey + " has channels-url but no bot-token");
        }
        List<IntegrationRoom> channels = new ArrayList<>();
        for (IntegrationRoom parent : parents) {
            for (IntegrationRoomsResponse.Channel channel : channelsIn(providerKey, provider, parent)) {
                channels.add(new IntegrationRoom(channel.id(), parent.name() + " / " + channel.name()));
            }
        }
        return List.copyOf(channels);
    }

    /**
     * 봇 토큰은 연동별 값이 아니라 앱 전역 값 하나다. 그래서 {@code Authorization}에 실리는 것은 사용자를
     * 대신하는 토큰이 아니고, 문서가 규정하는 접두사도 {@code Bearer}가 아니라 {@code Bot}이다.
     *
     * <p>봇이 들어가 있지 않은 길드는 403·404로 답한다. 사용자가 그 서버에는 봇을 넣지 않기로 한 것이고
     * 실패가 아니므로 조용히 건너뛴다. 그 밖의 응답은 우리 쪽 문제(잘못된 봇 토큰이면 401)이거나 제공자
     * 사정이므로 그대로 올린다 — 어느 쪽도 사용자의 재동의로 풀리지 않는다.
     */
    private List<IntegrationRoomsResponse.Channel> channelsIn(
            String providerKey, IntegrationProperties.Provider provider, IntegrationRoom parent) {
        IntegrationRoomsResponse.Channel[] channels;
        try {
            channels = restClient
                    .get()
                    .uri(provider.channelsUrl(), Map.of("roomId", parent.externalId()))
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
                .toList();
    }

    /** 401·403만 재동의로 읽는다. 나머지는 제공자 사정이고 연동 상태를 건드릴 근거가 아니다. */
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
