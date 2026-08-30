package com.jaeychoi.omnime.infrastructure.security;

import java.util.List;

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
 * <p>실패를 두 종류로 나눈다. 401·403은 이 토큰으로는 안 된다는 뜻이라 다시 시도해도 같은 답이고,
 * 나머지는 제공자 사정이다. 이걸 구분하지 않으면 제공자가 잠깐 흔들린 날 멀쩡한 연동이 전부 재동의
 * 상태로 떨어진다.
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
        return response.toRooms();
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
