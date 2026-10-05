package com.jaeychoi.omnime.domain.integration.message;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;

/**
 * 수신 경로의 공통 보장을 고정한다 — 서명이 서지 않으면 아무것도 나가지 않는다, 아무도 고르지 않은 방은
 * 버린다, <b>같은 방의 메시지는 한 번만 받는다</b>(본문 조회 한 번, 대기열에 한 번), 판정도 저장도 여기서
 * 하지 않는다. 전부 제공자 어댑터가 아니라 여기서 서야 제공자를 늘려도 같은 보장이 유지된다.
 */
class ReceiveIntegrationMessageTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final Instant SENT_AT = Instant.parse("2026-08-28T23:59:00Z");
    private static final Duration SEEN_RETENTION = Duration.ofDays(1);
    private static final String ACCOUNT = "webex-user-1";

    private final IntegrationFixture.InMemoryRooms rooms = new IntegrationFixture.InMemoryRooms();
    private final IntegrationFixture.InMemoryConnections connections =
            new IntegrationFixture.InMemoryConnections(rooms);
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();
    private final StubInboundEvents provider = new StubInboundEvents();

    /** 기억의 시계만 따로 움직인다. 하루가 지나는 것을 기다리지 않고 넘긴다. */
    private final AtomicReference<Instant> memoryNow = new AtomicReference<>(NOW);

    private final IntegrationFixture.InMemorySeenMessages seen =
            new IntegrationFixture.InMemorySeenMessages(memoryNow::get, SEEN_RETENTION);

    private final RefreshIntegrationConnection refresh = new RefreshIntegrationConnection(
            connections, oauth, Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC));

    private final StubScreeningQueue screening = new StubScreeningQueue();

    private final ReceiveIntegrationMessage receive = new ReceiveIntegrationMessage(
            List.of(provider), connections, refresh, seen, screening, Clock.fixed(NOW, ZoneOffset.UTC));

    /**
     * 수신 경로가 하는 일의 전부다. 판정도 저장도 하지 않고, 워커가 판정과 저장에 필요한 것을 전부
     * 실어 보낸다 — 아직 우리 쪽 id가 없으므로 id 하나만 실을 수 없다.
     */
    @Test
    void queuesAMessageFromARoomTheUserChoseWithoutStoringIt() {
        UUID connectionId = connectWithRooms(ACCOUNT, "room-1");
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));
        provider.text = "내일 3시에 회의";

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(outcome.queued()).isEqualTo(1);
        assertThat(screening.submitted)
                .extracting(
                        ScreeningCandidate::fetchedByConnectionId,
                        ScreeningCandidate::recipientConnectionIds,
                        ScreeningCandidate::externalRoomId,
                        ScreeningCandidate::externalMessageId,
                        ScreeningCandidate::text,
                        ScreeningCandidate::occurredAt,
                        ScreeningCandidate::receivedAt)
                .containsExactly(
                        tuple(connectionId, List.of(connectionId), "room-1", "message-1", "내일 3시에 회의", SENT_AT, NOW));
        assertThat(screening.submitted.getFirst().roomSpeaker())
                .as("방 단위로 받은 메시지라 방 묶음에 들어간다 — 제공자와 쓴 사람을 단다")
                .isEqualTo(new RoomSpeaker(WEBEX, "author-1"));
    }

    /**
     * 같은 방을 셋이 골랐다. 본문은 한 번 가져오고 대기열에도 한 번 실린다 — 받을 사람 셋을 달고.
     * 예전에는 여기서 사람마다 갈라져 본문 조회도 관문도 세 번이었다.
     */
    @Test
    void fetchesTheBodyOnceAndQueuesItOnceForEverySubscriberOfTheRoom() {
        UUID first = connectWithRooms(ACCOUNT, "room-1");
        UUID second = connectWithRooms("webex-user-2", "room-1");
        UUID third = connectWithRooms("webex-user-3", "room-1", "room-2");
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(provider.materializedWith).containsExactly(first);
        assertThat(outcome.queued()).isEqualTo(1);
        assertThat(screening.submitted)
                .extracting(ScreeningCandidate::recipientConnectionIds)
                .containsExactly(List.of(first, second, third));
    }

    /**
     * Webex는 구독한 사람마다 웹훅을 따로 보낸다. 첫 통이 방을 고른 모두의 몫을 받고, 나머지 통은 본문을
     * 부르기 전에 버린다 — 두 번째 사람의 웹훅이 첫 번째보다 먼저 닿아도 마찬가지다. 본문은 알려 온 계정의
     * 연동으로 부른다. 제공자가 방금 그 계정에게 알렸으니 읽을 수 있을 가능성이 가장 높다.
     */
    @Test
    void dropsTheSameMessageArrivingOncePerSubscriberBeforeFetchingIt() {
        UUID first = connectWithRooms(ACCOUNT, "room-1");
        UUID second = connectWithRooms("webex-user-2", "room-1");

        provider.refs = List.of(ref("webex-user-2", "room-1", "message-1"));
        InboundEventOutcome firstDelivery = receive.receive(event());
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));
        InboundEventOutcome secondDelivery = receive.receive(event());

        assertThat(provider.materializedWith).containsExactly(second);
        assertThat(screening.submitted)
                .extracting(ScreeningCandidate::recipientConnectionIds)
                .containsExactly(List.of(second, first));
        assertThat(firstDelivery.queued()).isEqualTo(1);
        assertThat(secondDelivery.duplicates()).isEqualTo(1);
        assertThat(secondDelivery.queued()).isZero();
    }

    /** 기억은 하루다. 그 안에 다시 오면 본문을 부르기 전에 버리고, 지나면 처음 보는 메시지로 다시 받는다. */
    @Test
    void forgetsASeenMessageAfterADay() {
        connectWithRooms(ACCOUNT, "room-1");
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));
        receive.receive(event());

        memoryNow.set(NOW.plus(SEEN_RETENTION).minusSeconds(1));
        InboundEventOutcome withinTheDay = receive.receive(event());
        memoryNow.set(NOW.plus(SEEN_RETENTION));
        InboundEventOutcome afterTheDay = receive.receive(event());

        assertThat(withinTheDay.duplicates()).isEqualTo(1);
        assertThat(afterTheDay.queued()).isEqualTo(1);
        assertThat(provider.materializedWith).hasSize(2);
        assertThat(screening.submitted).hasSize(2);
    }

    /**
     * 설치 단위로 구독하는 제공자는 사용자가 고르지 않은 대화의 메시지도 보내 온다. 이 필터가 없으면
     * 동의한 적 없는 대화가 우리 쪽으로 들어온다. 아무도 고르지 않았으면 본문을 부르지도 않는다.
     */
    @Test
    void dropsAMessageFromARoomNobodyChoseWithoutFetchingIt() {
        connectWithRooms(ACCOUNT, "room-1");
        provider.refs = List.of(ref(ACCOUNT, "room-2", "message-1"));

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(screening.submitted).isEmpty();
        assertThat(outcome.ignored()).isEqualTo(1);
        assertThat(provider.materializedWith).isEmpty();
    }

    /**
     * 방 id만 같고 다른 공간(워크스페이스·길드)에 있는 연동에게는 나눠 주지 않는다. 그 판단은 제공자가
     * 한다({@link InboundEventGateway#reaches}).
     */
    @Test
    void leavesOutSubscribersTheProviderSaysTheMessageDoesNotReach() {
        UUID sameSpace = connectWithRooms("T1:U1", "room-1");
        connectWithRooms("T2:U9", "room-1");
        provider.reaches = (ref, subscriber) -> subscriber.externalAccountId().startsWith("T1:");
        provider.refs = List.of(ref("T1:U1", "room-1", "message-1"));

        receive.receive(event());

        assertThat(screening.submitted)
                .extracting(ScreeningCandidate::recipientConnectionIds)
                .containsExactly(List.of(sameSpace));
    }

    /**
     * 앞사람의 토큰으로 읽을 수 없다고 하면 다음 사람의 토큰으로 부른다. 읽을 수 없다고 한 사람에게는
     * 남의 토큰으로 가져온 본문을 건네지 않는다. 아직 부르지 않은 사람은 그대로 받는다.
     */
    @Test
    void fetchesWithTheNextSubscriberWhenTheFirstIsDeniedAndLeavesTheDeniedOneOut() {
        UUID denied = connectWithRooms(ACCOUNT, "room-1");
        UUID next = connectWithRooms("webex-user-2", "room-1");
        UUID untried = connectWithRooms("webex-user-3", "room-1");
        provider.deniedTo.add(denied);
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(provider.materializedWith).containsExactly(denied, next);
        assertThat(outcome.queued()).isEqualTo(1);
        assertThat(screening.submitted)
                .extracting(ScreeningCandidate::fetchedByConnectionId, ScreeningCandidate::recipientConnectionIds)
                .containsExactly(tuple(next, List.of(next, untried)));
    }

    /**
     * 모두에게 거절되면 버린다. 기억도 지운다 — 같은 메시지가 다른 사람 몫이나 재전송으로 다시 오면
     * 그때 한 번 더 해 볼 수 있어야 한다.
     */
    @Test
    void dropsAndForgetsTheMessageWhenEverySubscriberIsDenied() {
        UUID first = connectWithRooms(ACCOUNT, "room-1");
        UUID second = connectWithRooms("webex-user-2", "room-1");
        provider.deniedTo.addAll(List.of(first, second));
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(outcome.ignored()).isEqualTo(1);
        assertThat(screening.submitted).isEmpty();
        assertThat(seen.forgotten).containsExactly(new RoomMessageKey(WEBEX, "room-1", "message-1"));
    }

    /**
     * 지워진 메시지나 제공자 장애는 누구의 토큰으로 불러도 답이 같다. 다음 사람에게 넘기지 않는다 — 넘기면
     * 제공자 호출만 사람 수만큼 는다. 이 메시지 하나만 버리고 이벤트는 정상으로 끝낸다. 요청을 실패시키면
     * 제공자가 전달 실패로 세고, Webex는 그것이 쌓이면 웹훅을 아예 꺼 버린다.
     */
    @Test
    void givesUpOnAMessageNobodyCanFetchWithoutTryingEverySubscriber() {
        connectWithRooms(ACCOUNT, "room-1");
        connectWithRooms("webex-user-2", "room-1");
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));
        provider.materializeFailure = new InboundMessageUnavailableException("webex message endpoint answered 404");

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(provider.materializedWith).hasSize(1);
        assertThat(screening.submitted).isEmpty();
        assertThat(outcome.ignored()).isEqualTo(1);
        assertThat(seen.forgotten).hasSize(1);
    }

    /** 토큰이 죽은 연동은 받는 사람에서도 본문을 부르는 사람에서도 빠진다. */
    @Test
    void leavesOutAConnectionThatNeedsToBeReconnected() {
        UUID stale = connectWithRooms(ACCOUNT, "room-1");
        connections.save(connections.saved.get(stale).needingReconsent());
        UUID live = connectWithRooms("webex-user-2", "room-1");
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));

        receive.receive(event());

        assertThat(provider.materializedWith).containsExactly(live);
        assertThat(screening.submitted)
                .extracting(ScreeningCandidate::recipientConnectionIds)
                .containsExactly(List.of(live));
    }

    /**
     * 방을 고른 사람이 전부 다시 연결해야 하는 상태면 받을 사람이 없다. 본문을 부르지 않는다 — 요청을
     * 실패시켜 제공자에게 재전송을 시키지도 않는다.
     */
    @Test
    void dropsAMessageWhenEverySubscriberNeedsToBeReconnected() {
        UUID stale = connectWithRooms(ACCOUNT, "room-1");
        connections.save(connections.saved.get(stale).needingReconsent());
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(provider.materializedWith).isEmpty();
        assertThat(outcome.ignored()).isEqualTo(1);
    }

    /**
     * 기억이 답하지 않으면 처음 본 것으로 받는다. 막으면 저장소 하나가 흔들린 것으로 모든 메시지가 사라진다
     * — 두 번 받아도 저장의 유니크가 두 번째를 튕긴다.
     */
    @Test
    void receivesTheMessageAnywayWhenTheMemoryIsDown() {
        connectWithRooms(ACCOUNT, "room-1");
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));
        seen.failure = new IllegalStateException("redis is down");

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(outcome.queued()).isEqualTo(1);
    }

    /**
     * 본문을 잇지 못해 요청을 실패로 돌려주는 제공자(Slack)는 같은 이벤트를 다시 보낸다. 그 재전송이
     * "이미 봤다"로 버려지지 않게 기억을 지운다.
     */
    @Test
    void forgetsTheMessageWhenReceivingItFailsSoTheRetryGetsThrough() {
        connectWithRooms(ACCOUNT, "room-1");
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));
        provider.materializeFailure = new IllegalStateException("slack message body was no longer available");

        assertThatThrownBy(() -> receive.receive(event())).isInstanceOf(IllegalStateException.class);
        provider.materializeFailure = null;
        InboundEventOutcome retry = receive.receive(event());

        assertThat(retry.queued()).isEqualTo(1);
    }

    /** 서명이 서지 않으면 파싱조차 하지 않는다. 이 경로에는 로그인 토큰이 없어 신원이 여기서만 선다. */
    @Test
    void queuesNothingWhenTheSignatureDoesNotVerify() {
        connectWithRooms(ACCOUNT, "room-1");
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));
        provider.verificationFailure =
                new InboundEventVerificationFailedException("webex signature did not match the request body");

        assertThatThrownBy(() -> receive.receive(event())).isInstanceOf(InboundEventVerificationFailedException.class);

        assertThat(screening.submitted).isEmpty();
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
    void answersTheProviderHandshakeWithoutQueuingAnything() {
        connectWithRooms(ACCOUNT, "room-1");
        provider.challenge = "3eZbrw1a";
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(outcome.handshakeChallenge()).contains("3eZbrw1a");
        assertThat(screening.submitted).isEmpty();
    }

    @Test
    void refusesAnEventForAProviderWeHaveNoGatewayFor() {
        assertThatThrownBy(() -> receive.receive(new RawInboundEvent("telegram", new byte[0], Map.of())))
                .isInstanceOf(IntegrationProviderNotFoundException.class);
    }

    /**
     * 대기열이 답하지 않으면 <b>그 메시지는 사라진다.</b> 저장이 관문 뒤로 옮겨 가면서 되찾을 곳이
     * 없어졌다.
     *
     * <p>그래도 요청을 실패시키지 않는다. 전달 실패가 쌓이면 Webex는 웹훅을 아예 꺼 버리고, 그러면
     * 사용자가 고른 모든 방이 함께 조용해진다 — 한 건을 잃는 것보다 나쁘다. 기억은 지워, 다른 사람 몫으로
     * 같은 메시지가 오면 그때 싣는다.
     */
    @Test
    void keepsTheWebhookHealthyWhenTheScreeningQueueIsDown() {
        connectWithRooms(ACCOUNT, "room-1");
        provider.refs = List.of(ref(ACCOUNT, "room-1", "message-1"));
        screening.failure = new IllegalStateException("redis is down");

        InboundEventOutcome outcome = receive.receive(event());

        assertThat(outcome.queued()).isZero();
        assertThat(outcome.ignored()).isEqualTo(1);
        assertThat(seen.forgotten).hasSize(1);
    }

    /** 연결한 순서가 곧 본문을 부르는 차례다. 만드는 순서대로 1초씩 늦게 연결한 것으로 둔다. */
    private UUID connectWithRooms(String externalAccountId, String... externalRoomIds) {
        UUID connectionId = connections
                .save(IntegrationConnection.connect(
                        UUID.randomUUID(),
                        IntegrationFixture.TEAM_ID,
                        WEBEX,
                        new IntegrationIdentity(externalAccountId, "a@example.com", null),
                        tokens("access-" + externalAccountId, "refresh-" + externalAccountId),
                        NOW.minusSeconds(3600).plusSeconds(connections.saved.size())))
                .id();
        rooms.replaceAll(
                connectionId,
                List.of(externalRoomIds).stream()
                        .map(id -> new IntegrationRoom(id, "Sprint 0"))
                        .toList());
        return connectionId;
    }

    private static InboundMessageRef ref(String externalAccountId, String externalRoomId, String externalMessageId) {
        return new InboundMessageRef(externalAccountId, externalRoomId, externalMessageId, SENT_AT, "author-1");
    }

    private static RawInboundEvent event() {
        return new RawInboundEvent(WEBEX, "{}".getBytes(StandardCharsets.UTF_8), Map.of("x-spark-signature", "abc"));
    }

    /** 제공자 어댑터 자리에 끼우는 대역. 골격이 실제로 돌아가는지는 이것으로 확인한다. */
    private static final class StubInboundEvents implements InboundEventGateway {

        private final List<String> parsed = new ArrayList<>();
        private final List<UUID> materializedWith = new ArrayList<>();
        private final Set<UUID> deniedTo = new HashSet<>();

        private List<InboundMessageRef> refs = List.of();
        private String text = "본문";
        private String challenge;
        private RuntimeException verificationFailure;
        private RuntimeException materializeFailure;
        private BiPredicate<InboundMessageRef, IntegrationConnection> reaches = (ref, subscriber) -> true;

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
        public boolean reaches(InboundMessageRef ref, IntegrationConnection subscriber) {
            return reaches.test(ref, subscriber);
        }

        @Override
        public InboundMessage materialize(IntegrationConnection connection, InboundMessageRef ref) {
            materializedWith.add(connection.id());
            if (deniedTo.contains(connection.id())) {
                throw new InboundMessageDeniedException(
                        "webex message endpoint denied this connection with 403",
                        new IllegalStateException("403 Forbidden"));
            }
            if (materializeFailure != null) {
                throw materializeFailure;
            }
            return new InboundMessage(ref, text);
        }
    }

    /** 실린 것을 기억하는 대기열. 실패를 흉내낼 수 있어야 웹훅이 살아남는지 확인할 수 있다. */
    private static final class StubScreeningQueue implements MessageScreeningGateway {

        private final List<ScreeningCandidate> submitted = new ArrayList<>();
        private RuntimeException failure;

        @Override
        public void submit(ScreeningCandidate candidate) {
            if (failure != null) {
                throw failure;
            }
            submitted.add(candidate);
        }
    }
}
