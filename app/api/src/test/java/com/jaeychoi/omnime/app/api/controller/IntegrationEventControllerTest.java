package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.InboundEventGateway;
import com.jaeychoi.omnime.domain.integration.message.InboundEventVerificationFailedException;
import com.jaeychoi.omnime.domain.integration.message.InboundMessage;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageScreening;
import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;
import com.jaeychoi.omnime.domain.integration.message.ReceiveIntegrationMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;

/**
 * 수신 엔드포인트의 HTTP 계약. 특히 <b>서명 계산에 쓸 원문 바이트가 그대로 도메인에 닿는지</b>를
 * 고정한다 — DTO로 파싱해 넘기면 공백 하나 차이로 HMAC이 어긋나고, 그 순간 이 엔드포인트의 유일한
 * 신원 확인 수단이 무너진다.
 */
class IntegrationEventControllerTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String ACCOUNT = "T1:U1";
    private static final String BODY = "{\"event\":{\"text\":\"내일 3시\"},  \"team_id\":\"T1\"}";

    private final FakeConnections connections = new FakeConnections();
    private final FakeRooms rooms = new FakeRooms();
    private final FakeReceivedMessages receivedMessages = new FakeReceivedMessages();
    private final RecordingGateway provider = new RecordingGateway();

    private final ReceiveIntegrationMessage receiveIntegrationMessage = new ReceiveIntegrationMessage(
            List.of(provider),
            connections,
            rooms,
            receivedMessages,
            new RefreshIntegrationConnection(
                    connections, new NeverCalledOAuth(), Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC)),
            text -> InboundMessageScreening.undecidable(),
            messageId -> {},
            Clock.fixed(NOW, ZoneOffset.UTC));

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
                    new IntegrationEventController(receiveIntegrationMessage))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    /**
     * 컨트롤러가 본문을 파싱하고 다시 직렬화하면 키 순서와 공백이 달라져 서명이 어긋난다. 검증에 쓰는
     * 바이트와 우리가 받은 바이트가 같아야 한다.
     */
    @Test
    void handsTheRawRequestBodyToTheProviderUnchanged() throws Exception {
        connectWithRoom("room-1");
        provider.refs = List.of(new InboundMessageRef(ACCOUNT, "room-1", "message-1", NOW));

        mockMvc.perform(events().content(BODY)).andExpect(status().isOk());

        assertThat(provider.verifiedBodies).containsExactly(BODY);
    }

    /** 헤더 이름의 대소문자는 제공자 문서와 실제 요청이 다를 수 있다. 이름으로 찾을 수 있어야 한다. */
    @Test
    void passesTheSignatureHeadersThrough() throws Exception {
        mockMvc.perform(events().content(BODY).header("X-Slack-Signature", "v0=abc"))
                .andExpect(status().isOk());

        assertThat(provider.verifiedSignatures).containsExactly("v0=abc");
    }

    @Test
    void answersTheAddressVerificationHandshakeWithTheChallenge() throws Exception {
        provider.challenge = "3eZbrw1aB5cR";

        mockMvc.perform(events().content("{\"type\":\"url_verification\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string("3eZbrw1aB5cR"));
    }

    /** 사유를 되돌려 주면 서명을 맞춰 보는 실마리가 된다. 이 주소는 인증 없이 열려 있다. */
    @Test
    void refusesAnEventWhoseSignatureDoesNotVerifyWithoutSayingWhy() throws Exception {
        provider.verificationFailure =
                new InboundEventVerificationFailedException("timestamp is 11 minutes old, replay window is 5 minutes");

        mockMvc.perform(events().content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(Matchers.not(Matchers.containsString("replay window"))));
    }

    @Test
    void storesAMessageFromARoomTheUserChose() throws Exception {
        connectWithRoom("room-1");
        provider.refs = List.of(new InboundMessageRef(ACCOUNT, "room-1", "message-1", NOW));

        mockMvc.perform(events().content(BODY)).andExpect(status().isOk());

        assertThat(receivedMessages.saved).extracting(ReceivedMessage::body).containsExactly("내일 3시");
    }

    /** 설치 단위로 구독하는 제공자는 고르지 않은 대화의 메시지도 보내 온다. 200으로 받되 저장하지 않는다. */
    @Test
    void acceptsButDropsAMessageFromARoomTheUserDidNotChoose() throws Exception {
        connectWithRoom("room-1");
        provider.refs = List.of(new InboundMessageRef(ACCOUNT, "room-2", "message-1", NOW));

        mockMvc.perform(events().content(BODY)).andExpect(status().isOk());

        assertThat(receivedMessages.saved).isEmpty();
    }

    /** 재전송이 와도 유니크 제약이 막는다는 것이 이 엔드포인트가 200을 자신 있게 주는 근거다. */
    @Test
    void storesTheSameMessageOnlyOnceWhenTheProviderRetries() throws Exception {
        connectWithRoom("room-1");
        provider.refs = List.of(new InboundMessageRef(ACCOUNT, "room-1", "message-1", NOW));

        mockMvc.perform(events().content(BODY)).andExpect(status().isOk());
        mockMvc.perform(events().content(BODY).header("X-Slack-Retry-Num", "1")).andExpect(status().isOk());

        assertThat(receivedMessages.saved).hasSize(1);
    }

    @Test
    void refusesAProviderWeDoNotReceiveEventsFor() throws Exception {
        mockMvc.perform(post("/v1/integrations/telegram/events")
                        .contentType("application/json")
                        .content(BODY))
                .andExpect(status().isNotFound());
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder events() {
        return post("/v1/integrations/slack/events").contentType("application/json");
    }

    private void connectWithRoom(String externalRoomId) {
        IntegrationConnection connection = connections.save(IntegrationConnection.connect(
                USER_ID,
                "slack",
                new IntegrationIdentity(ACCOUNT, null, "회사"),
                new IntegrationTokens("xoxp-1", null, null, null),
                NOW));
        rooms.replaceAll(connection.id(), List.of(new IntegrationRoom(externalRoomId, "Sprint 0")));
    }

    /** 제공자 어댑터 자리에 끼우는 대역. 무엇을 넘겨받았는지 기록해 원문이 보존됐는지 확인한다. */
    private static final class RecordingGateway implements InboundEventGateway {

        private final List<String> verifiedBodies = new ArrayList<>();
        private final List<String> verifiedSignatures = new ArrayList<>();

        private List<InboundMessageRef> refs = List.of();
        private String challenge;
        private RuntimeException verificationFailure;

        @Override
        public String providerKey() {
            return "slack";
        }

        @Override
        public void verify(RawInboundEvent event) {
            verifiedBodies.add(event.bodyAsText());
            event.header("x-slack-signature").ifPresent(verifiedSignatures::add);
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
            return refs;
        }

        @Override
        public InboundMessage materialize(IntegrationConnection connection, InboundMessageRef ref) {
            return new InboundMessage(ref, "내일 3시");
        }
    }

    private static final class FakeConnections implements IntegrationConnectionRepository {

        private final Map<UUID, IntegrationConnection> saved = new LinkedHashMap<>();

        @Override
        public List<IntegrationConnection> findAllByUserId(UUID userId) {
            return List.copyOf(saved.values());
        }

        @Override
        public Optional<IntegrationConnection> findByIdAndUserId(UUID id, UUID userId) {
            return Optional.ofNullable(saved.get(id));
        }

        @Override
        public Optional<IntegrationConnection> findById(UUID id) {
            return Optional.ofNullable(saved.get(id));
        }

        @Override
        public Optional<IntegrationConnection> findByUserIdAndProviderKeyAndExternalAccountId(
                UUID userId, String providerKey, String externalAccountId) {
            return Optional.empty();
        }

        @Override
        public List<IntegrationConnection> findAllByProviderKeyAndExternalAccountId(
                String providerKey, String externalAccountId) {
            return saved.values().stream()
                    .filter(connection -> connection.providerKey().equals(providerKey)
                            && connection.externalAccountId().equals(externalAccountId))
                    .toList();
        }

        /**
         * 이 컨트롤러 테스트가 열지 않는 경로다. 그래도 포트의 규칙대로 구현해 둔다 — 빈 목록을
         * 돌려주는 대역은 나중에 이 자리를 쓰는 테스트를 조용히 통과시킨다.
         */
        @Override
        public List<IntegrationConnection> findConnectedExpiringBefore(Instant threshold, int limit) {
            return saved.values().stream()
                    .filter(connection -> connection.status() == IntegrationConnectionStatus.CONNECTED)
                    .filter(connection -> connection.accessTokenExpiresAt() != null)
                    .filter(connection -> !connection.accessTokenExpiresAt().isAfter(threshold))
                    .sorted(Comparator.comparing(IntegrationConnection::accessTokenExpiresAt))
                    .limit(limit)
                    .toList();
        }

        @Override
        public IntegrationConnection save(IntegrationConnection connection) {
            saved.put(connection.id(), connection);
            return connection;
        }

        @Override
        public void deleteById(UUID id) {
            saved.remove(id);
        }
    }

    private static final class FakeRooms implements IntegrationRoomRepository {

        private final Map<UUID, List<IntegrationRoom>> byConnection = new LinkedHashMap<>();

        @Override
        public List<IntegrationRoom> findAllByConnectionId(UUID connectionId) {
            return byConnection.getOrDefault(connectionId, List.of());
        }

        @Override
        public void replaceAll(UUID connectionId, List<IntegrationRoom> selected) {
            byConnection.put(connectionId, List.copyOf(selected));
        }
    }

    private static final class FakeReceivedMessages implements ReceivedMessageRepository {

        private final List<ReceivedMessage> saved = new ArrayList<>();

        @Override
        public boolean existsByConnectionIdAndExternalMessageId(UUID connectionId, String externalMessageId) {
            return saved.stream()
                    .anyMatch(message -> message.connectionId().equals(connectionId)
                            && message.externalMessageId().equals(externalMessageId));
        }

        @Override
        public Optional<ReceivedMessage> findById(UUID id) {
            return saved.stream().filter(message -> message.id().equals(id)).findFirst();
        }

        @Override
        public Optional<ReceivedMessage> saveIfAbsent(ReceivedMessage message) {
            if (existsByConnectionIdAndExternalMessageId(message.connectionId(), message.externalMessageId())) {
                return Optional.empty();
            }
            saved.add(message);
            return Optional.of(message);
        }

        /** 선별을 끝맺는 것은 워커의 일이다. 수신 경로가 이 셋을 부르면 그 자체가 잘못이다. */
        @Override
        public List<UUID> findPendingScreeningBefore(Instant threshold, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void markAccepted(UUID id, Float relevanceScore) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void markRejected(UUID id, Float relevanceScore) {
            throw new UnsupportedOperationException();
        }
    }

    /** 만료가 없는 토큰이라 갱신할 일이 없다. 불리면 그 자체가 잘못이다. */
    private static final class NeverCalledOAuth implements IntegrationOAuthGateway {

        @Override
        public URI authorizeUrl(String providerKey, String state) {
            throw new UnsupportedOperationException();
        }

        @Override
        public IntegrationTokens exchangeCode(String providerKey, String code) {
            throw new UnsupportedOperationException();
        }

        @Override
        public IntegrationTokens refresh(String providerKey, String refreshToken) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void revoke(String providerKey, String accessToken) {
            throw new UnsupportedOperationException();
        }
    }
}
