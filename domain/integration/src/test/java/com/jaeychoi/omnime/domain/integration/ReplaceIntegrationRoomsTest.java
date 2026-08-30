package com.jaeychoi.omnime.domain.integration;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 방 선택은 사용자의 의도이고 구독은 그것을 제공자 쪽에 반영한 부수 효과다. 둘 중 무엇이 무엇을
 * 막을 수 있는지를 고정한다.
 */
class ReplaceIntegrationRoomsTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.InMemoryRooms rooms = new IntegrationFixture.InMemoryRooms();
    private final IntegrationFixture.StubRoomLookup roomLookup = new IntegrationFixture.StubRoomLookup();
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();
    private final IntegrationFixture.InMemoryMessageSubscriptions subscriptions =
            new IntegrationFixture.InMemoryMessageSubscriptions();
    private final IntegrationFixture.RecordingSubscriptionGateway gateway =
            new IntegrationFixture.RecordingSubscriptionGateway();

    private final RefreshIntegrationConnection refresh = new RefreshIntegrationConnection(
            connections, oauth, Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC));

    private final ReplaceIntegrationRooms replace = new ReplaceIntegrationRooms(
            new ListIntegrationRooms(connections, rooms, roomLookup, refresh),
            rooms,
            connections,
            refresh,
            subscriptions,
            gateway);

    @Test
    void subscribesToNewlyChosenRoomsAndUnsubscribesFromDroppedOnes() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"), new IntegrationRoom("room-2", "잡담"));
        replace.replace(USER_ID, connectionId, List.of("room-1"));

        replace.replace(USER_ID, connectionId, List.of("room-2"));

        assertThat(gateway.subscribed).containsExactly("room-1", "room-2");
        assertThat(gateway.unsubscribed).containsExactly("room-1");
        assertThat(subscriptions.findAllByConnectionId(connectionId))
                .extracting(MessageSubscription::externalRoomId)
                .containsExactly("room-2");
    }

    /**
     * 같은 방을 두 번 걸면 제공자 쪽에 등록이 둘 생기고 메시지 하나가 두 번 배달된다. 저장은 유니크
     * 제약이 막지만 본문 조회는 두 번 난다.
     */
    @Test
    void doesNotSubscribeAgainToARoomThatIsAlreadySubscribed() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"), new IntegrationRoom("room-2", "잡담"));
        replace.replace(USER_ID, connectionId, List.of("room-1"));

        replace.replace(USER_ID, connectionId, List.of("room-1", "room-2"));

        assertThat(gateway.subscribed).containsExactly("room-1", "room-2");
        assertThat(subscriptions.findAllByConnectionId(connectionId)).hasSize(2);
    }

    /**
     * 제공자가 흔들렸다는 이유로 사용자가 고른 것을 되돌리면, 앱은 저장했다고 믿은 화면을 그리고 서버는
     * 다른 상태를 들고 있게 된다.
     */
    @Test
    void keepsTheRoomSelectionEvenWhenTheProviderRefusesToSubscribe() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));
        gateway.failure = new MessageSubscriptionFailedException("webhook registration answered 503");

        assertThat(replace.replace(USER_ID, connectionId, List.of("room-1")))
                .containsExactly(new IntegrationRoomSelection("room-1", "Sprint 0", true));
        assertThat(rooms.byConnection.get(connectionId)).containsExactly(new IntegrationRoom("room-1", "Sprint 0"));
        assertThat(subscriptions.findAllByConnectionId(connectionId))
                .as("걸지 못한 구독은 행이 없다는 사실로 남고 다음 저장이 다시 시도한다")
                .isEmpty();
    }

    /** 수집을 멈추는 요청이 제공자 사정으로 막히면 사용자는 빠져나올 방법이 없다. */
    @Test
    void stillDropsTheSelectionWhenTheProviderRefusesToUnsubscribe() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));
        replace.replace(USER_ID, connectionId, List.of("room-1"));
        gateway.failure = new MessageSubscriptionFailedException("webhook removal answered 503");

        replace.replace(USER_ID, connectionId, List.of());

        assertThat(rooms.byConnection.get(connectionId)).isEmpty();
        assertThat(subscriptions.findAllByConnectionId(connectionId)).isEmpty();
    }

    /** 앱 단위로 이미 구독하고 있는 제공자는 걸 것이 없다. 빈 목록은 실패가 아니다. */
    @Test
    void acceptsAGatewayThatRegistersNothing() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));
        ReplaceIntegrationRooms alreadySubscribed = new ReplaceIntegrationRooms(
                new ListIntegrationRooms(connections, rooms, roomLookup, refresh),
                rooms,
                connections,
                refresh,
                subscriptions,
                new NothingToRegister());

        alreadySubscribed.replace(USER_ID, connectionId, List.of("room-1"));

        assertThat(rooms.byConnection.get(connectionId)).containsExactly(new IntegrationRoom("room-1", "Sprint 0"));
        assertThat(subscriptions.findAllByConnectionId(connectionId)).isEmpty();
    }

    private UUID connect() {
        return connections
                .save(IntegrationConnection.connect(USER_ID, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW))
                .id();
    }

    /** 설치 단위로 모든 메시지를 보내 주는 제공자. "구독한다"가 이미 참이라 등록할 것이 없다. */
    private static final class NothingToRegister implements MessageSubscriptionGateway {

        @Override
        public List<MessageSubscription> subscribe(IntegrationConnection connection, List<IntegrationRoom> rooms) {
            return List.of();
        }

        @Override
        public void unsubscribe(IntegrationConnection connection, List<MessageSubscription> subscriptions) {}
    }
}
