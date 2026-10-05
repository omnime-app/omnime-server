package com.jaeychoi.omnime.infrastructure.integration.webex;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.message.InboundEventVerificationFailedException;
import com.jaeychoi.omnime.domain.integration.message.InboundMessage;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageDeniedException;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageUnavailableException;
import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture;

/**
 * 수신 경로에서 신원이 서는 유일한 자리를 고정한다. 이 엔드포인트에는 로그인 토큰이 없으므로 서명이
 * 서지 않으면 아무것도 믿을 수 없고, 그 서명의 열쇠는 <b>웹훅마다 다른</b> 비밀값이다.
 *
 * <p>본문이 이벤트에 실려 오지 않는다는 것도 함께 고정한다. Webex는 방 메시지를 암호화해 두고 우리
 * 토큰 없이는 복호화하지 못해 id만 보내며, 그 조회가 실패해도 이벤트 전체를 실패시키지 않는다.
 */
class WebexInboundEventGatewayTest {

    private static final String WEBHOOK_ID = "Y2lzY29zcGFyazovL3VzL1dFQkhPT0svMQ";
    private static final String SECRET = "webhook-secret-1";
    private static final String ACCOUNT = "Y2lzY29zcGFyazovL3VzL1BFT1BMRS8x";
    private static final Instant NOW = Instant.parse("2026-08-30T00:00:00Z");

    private static final String MESSAGE_CREATED =
            """
            {
              "id": "%s",
              "name": "Omnime inbound messages",
              "resource": "messages",
              "event": "created",
              "orgId": "Y2lzY29zcGFyazovL3VzL09SR0FOSVpBVElPTi8x",
              "createdBy": "%s",
              "appId": "Y2lzY29zcGFyazovL3VzL0FQUExJQ0FUSU9OLzE",
              "ownedBy": "creator",
              "status": "active",
              "actorId": "Y2lzY29zcGFyazovL3VzL1BFT1BMRS85OQ",
              "data": {
                "id": "Y2lzY29zcGFyazovL3VzL01FU1NBR0UvMQ",
                "roomId": "Y2lzY29zcGFyazovL3VzL1JPT00vMQ",
                "roomType": "group",
                "personId": "Y2lzY29zcGFyazovL3VzL1BFT1BMRS85OQ",
                "personEmail": "someone@example.com",
                "created": "2026-08-29T23:59:00.767Z"
              }
            }
            """
                    .formatted(WEBHOOK_ID, ACCOUNT);

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final InMemorySubscriptions subscriptions = new InMemorySubscriptions();

    private final WebexInboundEventGateway gateway = new WebexInboundEventGateway(
            builder.build(),
            IntegrationPropertiesFixture.allProviders(),
            subscriptions,
            new ObjectMapper().registerModule(new JavaTimeModule()),
            Clock.fixed(NOW, ZoneOffset.UTC));

    /**
     * 비밀값은 앱 전역이 아니라 웹훅마다 다르다. 그것을 되찾는 유일한 열쇠가 본문의 웹훅 id이므로, 다른
     * 웹훅의 비밀값이 저장돼 있어도 이 요청은 자기 것으로만 검증돼야 한다.
     */
    @Test
    void verifiesTheSignatureWithTheSecretOfTheWebhookThatSentTheEvent() {
        subscriptions.add("other-webhook", "another-secret");
        subscriptions.add(WEBHOOK_ID, SECRET);

        gateway.verify(event(MESSAGE_CREATED, sign(MESSAGE_CREATED, SECRET)));

        assertThat(subscriptions.lookedUp).containsExactly(WEBHOOK_ID);
    }

    /** 본문이 한 글자만 달라도 HMAC이 어긋난다. 그것이 원문 바이트 위에서 계산하는 이유다. */
    @Test
    void refusesAnEventWhoseBodyWasChangedAfterItWasSigned() {
        subscriptions.add(WEBHOOK_ID, SECRET);
        String signature = sign(MESSAGE_CREATED, SECRET);
        String tampered = MESSAGE_CREATED.replace("Y2lzY29zcGFyazovL3VzL1JPT00vMQ", "Y2lzY29zcGFyazovL3VzL1JPT00vOQ");

        assertThatThrownBy(() -> gateway.verify(event(tampered, signature)))
                .isInstanceOf(InboundEventVerificationFailedException.class);
    }

    @Test
    void refusesAnEventSignedWithADifferentSecret() {
        subscriptions.add(WEBHOOK_ID, SECRET);

        assertThatThrownBy(() -> gateway.verify(event(MESSAGE_CREATED, sign(MESSAGE_CREATED, "not-our-secret"))))
                .isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /** 우리가 걸지 않은 웹훅이 보낸 요청은 검증할 열쇠가 없다. 열쇠가 없는 것이 곧 실패다. */
    @Test
    void refusesAnEventFromAWebhookWeNeverRegistered() {
        assertThatThrownBy(() -> gateway.verify(event(MESSAGE_CREATED, sign(MESSAGE_CREATED, SECRET))))
                .isInstanceOf(InboundEventVerificationFailedException.class);
    }

    @Test
    void refusesAnEventWithoutASignatureHeader() {
        subscriptions.add(WEBHOOK_ID, SECRET);

        assertThatThrownBy(() -> gateway.verify(
                        new RawInboundEvent("webex", MESSAGE_CREATED.getBytes(StandardCharsets.UTF_8), Map.of())))
                .isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /** HTTP 헤더는 대소문자를 구분하지 않고, 프록시와 HTTP/2 클라이언트는 소문자로 넘긴다. */
    @Test
    void readsTheSignatureHeaderWhateverItsCase() {
        subscriptions.add(WEBHOOK_ID, SECRET);

        gateway.verify(new RawInboundEvent(
                "webex",
                MESSAGE_CREATED.getBytes(StandardCharsets.UTF_8),
                Map.of("x-spark-signature", sign(MESSAGE_CREATED, SECRET))));
    }

    /** Webex는 주소 소유를 확인하지 않고 등록 즉시 보내기 시작한다. 되돌려 줄 것이 없다. */
    @Test
    void answersNoHandshakeBecauseWebexNeverAsksForOne() {
        assertThat(gateway.handshake(event(MESSAGE_CREATED, sign(MESSAGE_CREATED, SECRET))))
                .isEmpty();
    }

    /**
     * 계정은 웹훅을 만든 사람({@code createdBy})이지 메시지를 쓴 사람({@code data.personId})이 아니다.
     * 둘을 헷갈리면 남이 쓴 메시지가 주인 없는 이벤트로 버려지고, 우리 계정이 쓴 것만 저장된다.
     */
    @Test
    void readsTheConnectedAccountFromTheWebhookCreatorRatherThanTheMessageAuthor() {
        assertThat(gateway.parse(event(MESSAGE_CREATED, "unused")))
                .containsExactly(new InboundMessageRef(
                        ACCOUNT,
                        "Y2lzY29zcGFyazovL3VzL1JPT00vMQ",
                        "Y2lzY29zcGFyazovL3VzL01FU1NBR0UvMQ",
                        Instant.parse("2026-08-29T23:59:00.767Z"),
                        "Y2lzY29zcGFyazovL3VzL1BFT1BMRS85OQ"));
    }

    /** 우리가 등록한 것은 messages/created뿐이지만, 다른 것이 와도 조용히 버린다. */
    @Test
    void ignoresEventsThatAreNotANewMessage() {
        String deleted = MESSAGE_CREATED.replace("\"event\": \"created\"", "\"event\": \"deleted\"");
        String membership = MESSAGE_CREATED.replace("\"resource\": \"messages\"", "\"resource\": \"memberships\"");

        assertThat(gateway.parse(event(deleted, "unused"))).isEmpty();
        assertThat(gateway.parse(event(membership, "unused"))).isEmpty();
    }

    /** 페이로드에 본문이 없다. 본문을 아는 유일한 경로가 사용자 토큰으로 여는 메시지 조회다. */
    @Test
    void fetchesTheMessageBodyBecauseTheEventDoesNotCarryIt() {
        server.expect(requestTo("https://webexapis.com/v1/messages/message-1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(withSuccess(
                        """
                        {
                          "id": "message-1",
                          "roomId": "room-1",
                          "text": "내일 3시에 회의",
                          "personEmail": "someone@example.com",
                          "created": "2026-08-29T23:59:00.767Z"
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        InboundMessage message = gateway.materialize(connection("access-1"), ref());

        server.verify();
        assertThat(message).isEqualTo(new InboundMessage(ref(), "내일 3시에 회의"));
    }

    /** 첨부만 있는 메시지에는 text가 없다. 빈 본문으로 두면 그 사실이 그대로 남는다. */
    @Test
    void readsAMessageWithoutTextAsAnEmptyBody() {
        server.expect(requestTo("https://webexapis.com/v1/messages/message-1"))
                .andRespond(withSuccess("{\"id\":\"message-1\",\"roomId\":\"room-1\"}", MediaType.APPLICATION_JSON));

        assertThat(gateway.materialize(connection("access-1"), ref()).text()).isEmpty();
    }

    /**
     * 지워진 메시지는 다시 물어도 답이 같다. 여기서 요청을 실패시키면 Webex가 전달 실패로 세고, 그것이
     * 쌓이면 웹훅을 아예 꺼 버린다 — 메시지 하나 때문에 그 연동의 수신 전체를 잃는다.
     */
    @Test
    void givesUpOnASingleMessageInsteadOfFailingTheWholeEvent() {
        server.expect(requestTo("https://webexapis.com/v1/messages/message-1"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> gateway.materialize(connection("access-1"), ref()))
                .isInstanceOf(InboundMessageUnavailableException.class);
    }

    /**
     * 잠깐 흔들린 것도 같은 결말이다. 재시도할 큐도 배치도 없고, 여기서 500을 돌려주는 것은 웹훅을
     * 꺼지게 만드는 쪽으로만 쓰인다.
     */
    @Test
    void givesUpOnASingleMessageWhenTheProviderIsHavingTrouble() {
        server.expect(requestTo("https://webexapis.com/v1/messages/message-1")).andRespond(withServerError());

        assertThatThrownBy(() -> gateway.materialize(connection("access-1"), ref()))
                .isInstanceOf(InboundMessageUnavailableException.class);
    }

    /**
     * 401은 "이 토큰으로는 읽을 수 없다"다. 수신 경로가 같은 방을 고른 다음 사람의 토큰으로 다시 부를 수
     * 있게 따로 가른다. 여기서 재동의로 읽지는 않는다 — 그 전이는 방 목록 조회가 이미 갖고 있고 앱이 목록을
     * 열 때 같은 토큰으로 같은 답을 받는다. 두 곳에서 하면 한쪽만 고쳐진다.
     */
    @Test
    void reportsARejectedTokenAsDeniedToThisConnectionWithoutAskingForReconsent() {
        server.expect(requestTo("https://webexapis.com/v1/messages/message-1"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> gateway.materialize(connection("access-1"), ref()))
                .isInstanceOf(InboundMessageDeniedException.class);
    }

    /** 403도 이 사람이 읽을 수 없다는 말이다. 다른 사람의 토큰으로는 읽힐 수 있다. */
    @Test
    void reportsAForbiddenMessageAsDeniedToThisConnection() {
        server.expect(requestTo("https://webexapis.com/v1/messages/message-1"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> gateway.materialize(connection("access-1"), ref()))
                .isInstanceOf(InboundMessageDeniedException.class);
    }

    /** 지워진 메시지는 누구의 토큰으로 불러도 없다. 다음 사람에게 넘기라고 하지 않는다. */
    @Test
    void doesNotReportAMissingMessageAsDenied() {
        server.expect(requestTo("https://webexapis.com/v1/messages/message-1"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> gateway.materialize(connection("access-1"), ref()))
                .isInstanceOf(InboundMessageUnavailableException.class)
                .isNotInstanceOf(InboundMessageDeniedException.class);
    }

    /**
     * Webex 방 id는 Webex 전체에서 유일하다. 그 방을 고른 사람이면 이 이벤트를 만든 웹훅의 주인이 아니어도
     * 받는다 — 사람마다 오는 웹훅 가운데 첫 통이 모두의 몫을 받는다.
     */
    @Test
    void reachesEverySubscriberOfTheRoomWhoeverCreatedTheWebhook() {
        IntegrationConnection someoneElse = new IntegrationConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                "webex",
                "another-person",
                null,
                null,
                IntegrationConnectionStatus.CONNECTED,
                "access-2",
                "refresh-2",
                null,
                null,
                NOW,
                null,
                null,
                null);

        assertThat(gateway.reaches(ref(), someoneElse)).isTrue();
    }

    private static RawInboundEvent event(String body, String signature) {
        return new RawInboundEvent(
                "webex", body.getBytes(StandardCharsets.UTF_8), Map.of("X-Spark-Signature", signature));
    }

    private static InboundMessageRef ref() {
        return new InboundMessageRef(ACCOUNT, "room-1", "message-1", Instant.parse("2026-08-29T23:59:00Z"), null);
    }

    /** 접두사 없는 소문자 hex. 어댑터와 따로 계산해야 서명 규약이 실제로 고정된다. */
    private static String sign(String body, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static IntegrationConnection connection(String accessToken) {
        return new IntegrationConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                "webex",
                ACCOUNT,
                null,
                null,
                IntegrationConnectionStatus.CONNECTED,
                accessToken,
                "refresh-1",
                null,
                null,
                NOW,
                null,
                null,
                null);
    }

    /** 검증이 비밀값을 되찾는 길. 무엇으로 찾았는지가 이 테스트의 관심사라 그것을 기록해 둔다. */
    private static final class InMemorySubscriptions implements MessageSubscriptionRepository {

        private final List<MessageSubscription> saved = new ArrayList<>();
        private final List<String> lookedUp = new ArrayList<>();

        void add(String externalSubscriptionId, String secret) {
            saved.add(MessageSubscription.create(UUID.randomUUID(), externalSubscriptionId, secret));
        }

        @Override
        public List<MessageSubscription> findAllByConnectionId(UUID connectionId) {
            return saved.stream()
                    .filter(subscription -> subscription.connectionId().equals(connectionId))
                    .toList();
        }

        @Override
        public Optional<MessageSubscription> findByExternalSubscriptionId(String externalSubscriptionId) {
            lookedUp.add(externalSubscriptionId);
            return saved.stream()
                    .filter(subscription ->
                            subscription.externalSubscriptionId().equals(externalSubscriptionId))
                    .findFirst();
        }

        @Override
        public List<MessageSubscription> saveAll(List<MessageSubscription> subscriptions) {
            saved.addAll(subscriptions);
            return List.copyOf(subscriptions);
        }

        @Override
        public void deleteAll(List<MessageSubscription> subscriptions) {
            saved.removeAll(subscriptions);
        }
    }
}
