package com.jaeychoi.omnime.domain.integration.message;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;

/**
 * 수신 경로의 공통 보장을 고정한다 — 서명이 서지 않으면 아무것도 저장하지 않는다, 사용자가 고르지
 * 않은 방은 버린다, 같은 메시지는 두 번 들어가지 않는다. 셋 다 제공자 어댑터가 아니라 여기서 서야
 * 제공자를 늘려도 같은 보장이 유지된다.
 */
class ReceiveIntegrationMessageTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final Instant SENT_AT = Instant.parse("2026-08-28T23:59:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String ACCOUNT = "webex-user-1";

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.InMemoryRooms rooms = new IntegrationFixture.InMemoryRooms();
    private final IntegrationFixture.InMemoryReceivedMessages receivedMessages =
            new IntegrationFixture.InMemoryReceivedMessages();
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();
    private final StubInboundEvents provider = new StubInboundEvents();

    private final RefreshIntegrationConnection refresh = new RefreshIntegrationConnection(
            connections, oauth, Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC));

    private final StubInterpretationQueue interpretation = new StubInterpretationQueue();

    private final ReceiveIntegrationMessage receive = new ReceiveIntegrationMessage(
            List.of(provider),
            connections,
            rooms,
            receivedMessages,
            refresh,
            interpretation,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void storesAMessageFromARoomTheUserChose() {
        UUID connectionId = connectWithRooms("room-1");
        provider.refs = List.of(ref("room-1", "message-1"));
        provider.text = "내일 3시에 회의";

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(outcome.stored()).isEqualTo(1);
        assertThat(receivedMessages.saved)
                .extracting(
                        ReceivedMessage::connectionId,
                        ReceivedMessage::externalRoomId,
                        ReceivedMessage::externalMessageId,
                        ReceivedMessage::body,
                        ReceivedMessage::occurredAt,
                        ReceivedMessage::receivedAt)
                .containsExactly(tuple(connectionId, "room-1", "message-1", "내일 3시에 회의", SENT_AT, NOW));
    }

    /**
     * 설치 단위로 구독하는 제공자는 사용자가 고르지 않은 대화의 메시지도 보내 온다. 이 필터가 없으면
     * 동의한 적 없는 대화가 우리 저장소에 남는다.
     */
    @Test
    void dropsAMessageFromARoomTheUserDidNotChoose() {
        connectWithRooms("room-1");
        provider.refs = List.of(ref("room-2", "message-1"));

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(receivedMessages.saved).isEmpty();
        assertThat(outcome.ignored()).isEqualTo(1);
        assertThat(provider.materialized).as("고르지 않은 방이면 본문을 부르지도 않는다").isEmpty();
    }

    /** 제공자는 응답이 늦으면 같은 이벤트를 다시 보낸다. 재전송이 메시지를 두 개로 만들면 안 된다. */
    @Test
    void storesTheSameMessageOnlyOnceWhenTheProviderRetries() {
        connectWithRooms("room-1");
        provider.refs = List.of(ref("room-1", "message-1"));

        receive.receive(event());
        InboundEventOutcome retry = receive.receive(event());

        assertThat(receivedMessages.saved).hasSize(1);
        assertThat(retry.stored()).isZero();
    }

    /** 서명이 서지 않으면 파싱조차 하지 않는다. 이 경로에는 로그인 토큰이 없어 신원이 여기서만 선다. */
    @Test
    void storesNothingWhenTheSignatureDoesNotVerify() {
        connectWithRooms("room-1");
        provider.refs = List.of(ref("room-1", "message-1"));
        provider.verificationFailure =
                new InboundEventVerificationFailedException("webex signature did not match the request body");

        assertThatThrownBy(() -> receive.receive(event())).isInstanceOf(InboundEventVerificationFailedException.class);

        assertThat(receivedMessages.saved).isEmpty();
        assertThat(provider.parsed).isEmpty();
    }

    /** 확인 요청에도 서명이 실려 온다. 검증을 뒤로 미루면 누구나 우리에게 아무 문자열이나 되돌려 준다. */
    @Test
    void verifiesTheHandshakeBeforeAnsweringIt() {
        provider.challenge = "3eZbrw1a";
        provider.verificationFailure = new InboundEventVerificationFailedException("bad signature");

        assertThatThrownBy(() -> receive.receive(event())).isInstanceOf(InboundEventVerificationFailedException.class);
    }

    @Test
    void answersTheProviderHandshakeWithoutStoringAnything() {
        connectWithRooms("room-1");
        provider.challenge = "3eZbrw1a";
        provider.refs = List.of(ref("room-1", "message-1"));

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(outcome.handshakeChallenge()).contains("3eZbrw1a");
        assertThat(receivedMessages.saved).isEmpty();
    }

    /** 연동을 끊은 뒤에도 제공자가 한동안 보내 온다. 주인이 없는 이벤트는 조용히 버린다. */
    @Test
    void dropsAnEventForAnAccountNobodyHasConnected() {
        provider.refs = List.of(ref("room-1", "message-1"));

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(receivedMessages.saved).isEmpty();
        assertThat(outcome.ignored()).isEqualTo(1);
    }

    /** 같은 외부 계정을 두 사용자가 각각 연동할 수 있다. 하나만 고르면 나머지는 조용히 비어 있게 된다. */
    @Test
    void storesTheMessageForEveryUserWhoConnectedThatAccount() {
        connectWithRooms("room-1");
        UUID otherUsersConnection = connections
                .save(IntegrationConnection.connect(
                        UUID.randomUUID(), WEBEX, identity(), tokens("access-2", "refresh-2"), NOW))
                .id();
        rooms.replaceAll(otherUsersConnection, List.of(new IntegrationRoom("room-1", "Sprint 0")));
        provider.refs = List.of(ref("room-1", "message-1"));

        receive.receive(event());

        assertThat(receivedMessages.saved).hasSize(2);
    }

    /** 토큰이 죽은 연동은 본문을 가져올 방법이 없다. 요청을 실패시켜 제공자에게 재전송을 시키지 않는다. */
    @Test
    void skipsAConnectionThatNeedsToBeReconnected() {
        UUID connectionId = connectWithRooms("room-1");
        connections.save(connections.saved.get(connectionId).needingReconsent());
        provider.refs = List.of(ref("room-1", "message-1"));

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(receivedMessages.saved).isEmpty();
        assertThat(outcome.ignored()).isEqualTo(1);
    }

    /**
     * 본문을 못 가져온 메시지 하나가 이벤트 전체를 실패시키면 안 된다. 제공자는 그것을 전달 실패로
     * 세고, Webex는 그것이 쌓이면 웹훅을 아예 꺼 버린다 — 메시지 하나 때문에 그 연동의 수신 전체를
     * 잃는다. 같은 이벤트에 실려 온 나머지 메시지도 함께 죽는다.
     */
    @Test
    void dropsOnlyTheMessageWhoseBodyCouldNotBeFetched() {
        connectWithRooms("room-1");
        provider.refs = List.of(ref("room-1", "message-1"));
        provider.materializeFailure = new InboundMessageUnavailableException("webex message endpoint answered 404");

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(receivedMessages.saved).isEmpty();
        assertThat(outcome.ignored()).isEqualTo(1);
    }

    @Test
    void refusesAnEventForAProviderWeHaveNoGatewayFor() {
        assertThatThrownBy(() -> receive.receive(new RawInboundEvent("telegram", new byte[0], Map.of())))
                .isInstanceOf(IntegrationProviderNotFoundException.class);
    }

    /** 저장까지가 끝이 아니다. 여기서 넘기지 않으면 메신저 메시지는 영원히 해석되지 않는다. */
    @Test
    void queuesAStoredMessageForInterpretationWithTheProviderAsItsSource() {
        connectWithRooms("room-1");
        provider.refs = List.of(ref("room-1", "message-1"));
        provider.text = "내일 3시에 회의";

        receive.receive(event());

        assertThat(interpretation.queued)
                .extracting(ReceivedMessage::externalMessageId, ReceivedMessage::body)
                .containsExactly(tuple("message-1", "내일 3시에 회의"));
        assertThat(interpretation.sources)
                .as("같은 텍스트라도 메신저에서 온 것은 자동화 설정이 직접 입력과 다르다")
                .containsExactly(WEBEX);
        assertThat(interpretation.owners).containsExactly(USER_ID);
    }

    /** 재전송으로 저장이 건너뛰어졌으면 해석도 건너뛴다. 같은 메시지를 두 번 해석하지 않는다. */
    @Test
    void doesNotQueueTheSameMessageTwiceWhenTheProviderRetries() {
        connectWithRooms("room-1");
        provider.refs = List.of(ref("room-1", "message-1"));

        receive.receive(event());
        receive.receive(event());

        assertThat(interpretation.queued).hasSize(1);
    }

    @Test
    void doesNotQueueAMessageFromARoomTheUserDidNotChoose() {
        connectWithRooms("room-1");
        provider.refs = List.of(ref("room-2", "message-1"));

        receive.receive(event());

        assertThat(interpretation.queued).isEmpty();
    }

    /**
     * 대기열이 답하지 않아도 요청을 실패시키지 않는다. 전달 실패가 쌓이면 Webex는 웹훅을 아예 꺼
     * 버리고, 그러면 사용자가 고른 모든 방이 함께 조용해진다 — 메시지 하나가 해석되지 않는 것보다
     * 나쁘다.
     */
    @Test
    void keepsTheWebhookHealthyWhenTheInterpretationQueueIsDown() {
        connectWithRooms("room-1");
        provider.refs = List.of(ref("room-1", "message-1"));
        interpretation.failure = new IllegalStateException("redis is down");

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(outcome.stored()).isEqualTo(1);
        assertThat(receivedMessages.saved).hasSize(1);
    }

    private UUID connectWithRooms(String... externalRoomIds) {
        UUID connectionId = connections
                .save(IntegrationConnection.connect(USER_ID, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW))
                .id();
        rooms.replaceAll(
                connectionId,
                Arrays.stream(externalRoomIds)
                        .map(id -> new IntegrationRoom(id, "Sprint 0"))
                        .toList());
        return connectionId;
    }

    private static InboundMessageRef ref(String externalRoomId, String externalMessageId) {
        return new InboundMessageRef(ACCOUNT, externalRoomId, externalMessageId, SENT_AT);
    }

    private static RawInboundEvent event() {
        return new RawInboundEvent(WEBEX, "{}".getBytes(StandardCharsets.UTF_8), Map.of("x-spark-signature", "abc"));
    }

    /** 제공자 어댑터 자리에 끼우는 대역. 골격이 실제로 돌아가는지는 이것으로 확인한다. */
    private static final class StubInboundEvents implements InboundEventGateway {

        private final List<String> parsed = new ArrayList<>();
        private final List<String> materialized = new ArrayList<>();

        private List<InboundMessageRef> refs = List.of();
        private String text = "본문";
        private String challenge;
        private RuntimeException verificationFailure;
        private RuntimeException materializeFailure;

        @Override
        public String providerKey() {
            return WEBEX;
        }

        @Override
        public void verify(RawInboundEvent event) {
            if (verificationFailure != null) {
                throw verificationFailure;
            }
        }

        @Override
        public Optional<String> handshake(RawInboundEvent event) {
            return Optional.ofNullable(challenge);
        }

        @Override
        public List<InboundMessageRef> parse(RawInboundEvent event) {
            parsed.add(event.bodyAsText());
            return refs;
        }

        @Override
        public InboundMessage materialize(IntegrationConnection connection, InboundMessageRef ref) {
            materialized.add(ref.externalMessageId());
            if (materializeFailure != null) {
                throw materializeFailure;
            }
            return new InboundMessage(ref, text);
        }
    }

    /** 넘겨진 메시지를 기억하는 대기열. 실패를 흉내낼 수 있어야 웹훅이 살아남는지 확인할 수 있다. */
    private static final class StubInterpretationQueue implements MessageInterpretationGateway {

        private final List<ReceivedMessage> queued = new ArrayList<>();
        private final List<String> sources = new ArrayList<>();
        private final List<UUID> owners = new ArrayList<>();
        private RuntimeException failure;

        @Override
        public void enqueue(UUID userId, String providerKey, ReceivedMessage message) {
            if (failure != null) {
                throw failure;
            }
            owners.add(userId);
            sources.add(providerKey);
            queued.add(message);
        }
    }
}
