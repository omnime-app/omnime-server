package com.jaeychoi.omnime.infrastructure.integration.webex;

import java.net.URI;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionFailedException;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Webex 웹훅을 연동마다 하나씩 걸고 푼다({@code spark:webhooks_write}).
 *
 * <p><b>{@code filter}를 보내지 않는다.</b> Webex는 {@code filter=roomId=...}로 방마다 등록하는 것을
 * 허용하지만 그러면 사용자가 고른 방 수만큼 웹훅이 생기고, Webex는 전달이 계속 실패하면 <b>웹훅마다
 * 각각</b> 꺼 버린다 — 관리하고 되살려야 할 대상이 그만큼 늘어난다. 필터 없이 하나만 걸고 어느 방의
 * 메시지를 남길지는 {@code ReceiveIntegrationMessage}가 고른다. 그 걸러 내기는 설치 단위로 구독하는
 * 제공자 때문에 어차피 도메인에 있어야 했고, id 비교라 비용도 없다.
 *
 * <p>{@code secret}은 웹훅마다 새로 만들어 넘긴다. 앱 전역 비밀값이 아니라 이 등록 하나의 열쇠이므로,
 * 하나가 새도 그 연동의 이벤트만 위조할 수 있고 우리는 그 웹훅만 다시 걸면 된다.
 *
 * <p>실패를 재동의로 읽지 않는다. 401·403이라도 {@link MessageSubscriptionFailedException}으로 끝낸다 —
 * 이 경로는 사용자가 방을 저장하는 중이고, 선택은 이미 저장돼 있어야 한다는 것이 유스케이스의 판단이다.
 * 죽은 토큰은 같은 요청 앞에서 방 목록을 여는 {@code ListIntegrationRooms}가 이미 재동의로 옮긴다.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class WebexMessageSubscriptionGateway implements MessageSubscriptionGateway {

    /** Webex 콘솔의 웹훅 목록에서 이것이 무엇인지 알아볼 이름. 사용자에게 보이지는 않는다. */
    private static final String WEBHOOK_NAME = "Omnime inbound messages";

    private static final int SECRET_BYTES = 32;

    private final RestClient restClient;
    private final IntegrationProperties properties;
    private final SecureRandom random;

    @Override
    public String providerKey() {
        return WebexInboundEventGateway.PROVIDER_KEY;
    }

    /**
     * {@code rooms}는 등록 내용에 들어가지 않는다. 필터를 보내지 않으므로 어느 방을 골랐는지는 Webex가
     * 알 필요가 없고, 무엇을 저장할지는 도메인이 따로 거른다. 호출자가 "고른 방이 하나라도 있을 때"만
     * 부르므로 여기서는 등록 하나를 만드는 것이 전부다.
     */
    @Override
    public List<MessageSubscription> subscribe(IntegrationConnection connection, List<IntegrationRoom> rooms) {
        URI webhooksUrl = webhooksUrl();
        String secret = newSecret();

        WebexWebhook created;
        try {
            created = restClient
                    .post()
                    .uri(webhooksUrl)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + connection.accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(WebexWebhook.register(
                            WEBHOOK_NAME, properties.eventsUrl(WebexInboundEventGateway.PROVIDER_KEY), secret))
                    .retrieve()
                    .body(WebexWebhook.class);
        } catch (RestClientResponseException e) {
            log.warn("webex webhook registration answered {}", e.getStatusCode().value());
            throw new MessageSubscriptionFailedException(
                    "webex webhook registration answered " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            throw new MessageSubscriptionFailedException("webex webhook endpoint could not be reached", e);
        }
        if (created == null || !created.isUsable()) {
            throw new MessageSubscriptionFailedException("webex webhook registration did not answer with a webhook id");
        }
        // secret은 응답에 돌아오지 않는다. 우리가 넘긴 것을 그대로 들고 있어야 검증에서 되찾을 수 있다.
        return List.of(MessageSubscription.create(connection.id(), created.id(), secret));
    }

    /**
     * 이미 없는 웹훅(404)은 성공으로 읽는다. 우리가 이루려는 상태가 "이 등록이 없다"이고 그것은 이미
     * 참이다 — 여기서 실패로 올리면 호출자가 우리 행을 지우면서도 실패를 세게 되고, 다음 저장이 같은
     * 404를 다시 받는다.
     */
    @Override
    public void unsubscribe(IntegrationConnection connection, List<MessageSubscription> subscriptions) {
        String webhookUrl = webhooksUrl() + "/{webhookId}";
        for (MessageSubscription subscription : subscriptions) {
            try {
                restClient
                        .delete()
                        .uri(webhookUrl, Map.of("webhookId", subscription.externalSubscriptionId()))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + connection.accessToken())
                        .retrieve()
                        .toBodilessEntity();
            } catch (RestClientResponseException e) {
                if (e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                    continue;
                }
                log.warn("webex webhook removal answered {}", e.getStatusCode().value());
                throw new MessageSubscriptionFailedException(
                        "webex webhook removal answered " + e.getStatusCode().value(), e);
            } catch (RestClientException e) {
                throw new MessageSubscriptionFailedException("webex webhook endpoint could not be reached", e);
            }
        }
    }

    /**
     * 32바이트를 base64url로 적으면 43자다. {@link SecureRandom}을 쓰는 이유는 {@code state}와 같다 —
     * 예측 가능한 값이면 아무나 우리 수신 엔드포인트에 서명이 맞는 가짜 메시지를 넣을 수 있다.
     */
    private String newSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private URI webhooksUrl() {
        URI webhooksUrl =
                properties.provider(WebexInboundEventGateway.PROVIDER_KEY).webhooksUrl();
        if (webhooksUrl == null) {
            throw new IllegalStateException(
                    "integration.oauth." + WebexInboundEventGateway.PROVIDER_KEY + " has no webhooks-url");
        }
        return webhooksUrl;
    }
}
