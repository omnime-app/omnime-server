package com.jaeychoi.omnime.infrastructure.integration.webex;

import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.WEBEX_EVENTS_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.WEBEX_WEBHOOKS_URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionFailedException;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture;

/**
 * 등록의 계약을 고정한다 — 무엇을 보내고 무엇을 들고 오는지.
 *
 * <p>가장 중요한 것은 <b>연동마다 하나</b>라는 것과 {@code filter}를 보내지 않는다는 것이다. 방마다
 * 걸면 Webex가 전달 실패로 꺼 버리는 대상이 사용자의 방 선택 수만큼 늘어난다.
 *
 * <p>그다음이 {@code secret}이다. 우리가 만들어 넘긴 그 값을 그대로 들고 있어야 검증에서 되찾을 수
 * 있고, 응답에는 돌아오지 않으므로 잃어버리면 그 웹훅의 이벤트를 영영 검증하지 못한다.
 */
class WebexMessageSubscriptionGatewayTest {

    private static final UUID CONNECTION_ID = UUID.randomUUID();
    private static final String WEBHOOK_ID = "Y2lzY29zcGFyazovL3VzL1dFQkhPT0svMQ";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final WebexMessageSubscriptionGateway gateway = new WebexMessageSubscriptionGateway(
            builder.build(), IntegrationPropertiesFixture.allProviders(), new SecureRandom());

    @Test
    void answersToTheWebexProviderKey() {
        assertThat(gateway.providerKey()).isEqualTo("webex");
    }

    /**
     * 고른 방이 몇이든 웹훅은 하나다. {@code filter}를 보내면 방마다 등록이 생기고, Webex는 전달이 계속
     * 실패하면 웹훅마다 각각 꺼 버려 관리할 대상이 그만큼 늘어난다. 어느 방을 남길지는 우리가 거른다.
     */
    @Test
    void registersOneUnfilteredWebhookNoMatterHowManyRoomsAreChosen() {
        server.expect(requestTo(WEBEX_WEBHOOKS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andExpect(jsonPath("$.resource").value("messages"))
                .andExpect(jsonPath("$.event").value("created"))
                .andExpect(jsonPath("$.targetUrl").value(WEBEX_EVENTS_URL))
                .andExpect(jsonPath("$.filter").doesNotExist())
                .andRespond(withSuccess(webhook(), MediaType.APPLICATION_JSON));

        List<MessageSubscription> created = gateway.subscribe(
                connection("access-1"),
                List.of(new IntegrationRoom("room-1", "Sprint 0"), new IntegrationRoom("room-2", "잡담")));

        server.verify();
        assertThat(created).singleElement().satisfies(subscription -> {
            assertThat(subscription.connectionId()).isEqualTo(CONNECTION_ID);
            assertThat(subscription.externalSubscriptionId()).isEqualTo(WEBHOOK_ID);
        });
    }

    /**
     * 넘긴 비밀값을 그대로 들고 와야 한다. 응답에 돌아오지 않으므로 여기서 잃어버리면 그 웹훅이 보낸
     * 이벤트를 영영 검증하지 못하고, 사용자는 방을 골라 두고도 아무것도 받지 못한다.
     */
    @Test
    void keepsTheSecretItSentSoTheSignatureCanBeCheckedLater() {
        StringBuilder sentSecret = new StringBuilder();
        server.expect(requestTo(WEBEX_WEBHOOKS_URL))
                .andExpect(
                        request -> sentSecret.append(secretOf(request.getBody().toString())))
                .andRespond(withSuccess(webhook(), MediaType.APPLICATION_JSON));

        MessageSubscription created =
                gateway.subscribe(connection("access-1"), rooms()).getFirst();

        assertThat(created.secret()).isNotBlank().isEqualTo(sentSecret.toString());
    }

    /** 예측 가능한 비밀값이면 아무나 서명이 맞는 가짜 메시지를 우리에게 넣을 수 있다. */
    @Test
    void makesADifferentSecretForEveryWebhook() {
        server.expect(requestTo(WEBEX_WEBHOOKS_URL)).andRespond(withSuccess(webhook(), MediaType.APPLICATION_JSON));
        server.expect(requestTo(WEBEX_WEBHOOKS_URL)).andRespond(withSuccess(webhook(), MediaType.APPLICATION_JSON));

        String first =
                gateway.subscribe(connection("access-1"), rooms()).getFirst().secret();
        String second =
                gateway.subscribe(connection("access-1"), rooms()).getFirst().secret();

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void removesTheWebhookOnTheProviderSide() {
        server.expect(requestTo(WEBEX_WEBHOOKS_URL + "/" + WEBHOOK_ID))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        gateway.unsubscribe(connection("access-1"), List.of(subscription()));

        server.verify();
    }

    /** 이미 없는 웹훅은 우리가 이루려던 상태가 이미 참이라는 뜻이다. 실패로 올릴 이유가 없다. */
    @Test
    void treatsAWebhookThatIsAlreadyGoneAsRemoved() {
        server.expect(requestTo(WEBEX_WEBHOOKS_URL + "/" + WEBHOOK_ID)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        gateway.unsubscribe(connection("access-1"), List.of(subscription()));

        server.verify();
    }

    /** 걸지 못한 것을 걸었다고 적으면 사용자는 오지 않는 메시지를 기다린다. */
    @Test
    void reportsAFailureWhenTheProviderRefusesToRegister() {
        server.expect(requestTo(WEBEX_WEBHOOKS_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> gateway.subscribe(connection("access-1"), rooms()))
                .isInstanceOf(MessageSubscriptionFailedException.class);
    }

    /**
     * 401도 재동의로 읽지 않는다. 이 경로는 사용자가 방을 저장하는 중이고 선택은 이미 저장돼 있어야
     * 하며, 죽은 토큰은 같은 요청 앞에서 방 목록을 여는 조회가 이미 재동의로 옮긴다.
     */
    @Test
    void reportsARejectedTokenAsASubscriptionFailureRatherThanAReconsent() {
        server.expect(requestTo(WEBEX_WEBHOOKS_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> gateway.subscribe(connection("access-1"), rooms()))
                .isInstanceOf(MessageSubscriptionFailedException.class);
    }

    /** 웹훅 id가 없으면 나중에 지울 수도, 그 이벤트의 비밀값을 되찾을 수도 없다. */
    @Test
    void refusesARegistrationThatDidNotAnswerWithAWebhookId() {
        server.expect(requestTo(WEBEX_WEBHOOKS_URL)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.subscribe(connection("access-1"), rooms()))
                .isInstanceOf(MessageSubscriptionFailedException.class);
    }

    /** 공개 주소가 없으면 제공자에게 알려 줄 곳이 없다. 옛 주소나 빈 주소로 걸어 두고 넘어가지 않는다. */
    @Test
    void refusesToRegisterWithoutOurPublicAddress() {
        WebexMessageSubscriptionGateway withoutAddress = new WebexMessageSubscriptionGateway(
                builder.build(),
                IntegrationPropertiesFixture.withoutPublicBaseUrl("webex", IntegrationPropertiesFixture.webex()),
                new SecureRandom());

        assertThatThrownBy(() -> withoutAddress.subscribe(connection("access-1"), rooms()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("public-base-url");
    }

    private static String secretOf(String requestBody) {
        int start = requestBody.indexOf("\"secret\":\"") + "\"secret\":\"".length();
        return requestBody.substring(start, requestBody.indexOf('"', start));
    }

    private static String webhook() {
        return """
               {
                 "id": "%s",
                 "name": "Omnime inbound messages",
                 "targetUrl": "%s",
                 "resource": "messages",
                 "event": "created",
                 "status": "active",
                 "created": "2026-08-30T00:00:00.000Z"
               }
               """
                .formatted(WEBHOOK_ID, WEBEX_EVENTS_URL);
    }

    private static List<IntegrationRoom> rooms() {
        return List.of(new IntegrationRoom("room-1", "Sprint 0"));
    }

    private static MessageSubscription subscription() {
        return MessageSubscription.create(CONNECTION_ID, WEBHOOK_ID, "webhook-secret-1");
    }

    private static IntegrationConnection connection(String accessToken) {
        return new IntegrationConnection(
                CONNECTION_ID,
                UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                "webex",
                "webex-user-1",
                null,
                null,
                IntegrationConnectionStatus.CONNECTED,
                accessToken,
                "refresh-1",
                null,
                null,
                Instant.parse("2026-08-30T00:00:00Z"),
                null,
                null,
                null);
    }
}
