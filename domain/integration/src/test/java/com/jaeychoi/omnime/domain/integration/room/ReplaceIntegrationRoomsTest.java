package com.jaeychoi.omnime.domain.integration.room;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionFailedException;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.poll.InMemoryPolledRooms;
import com.jaeychoi.omnime.domain.integration.poll.PolledMessage;
import com.jaeychoi.omnime.domain.integration.team.InMemoryIntegrationTeams;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 방 선택은 사용자의 의도이고 구독은 그것을 제공자 쪽에 반영한 부수 효과다. 둘 중 무엇이 무엇을
 * 막을 수 있는지를 고정한다.
 *
 * <p>등록은 방이 아니라 <b>연동</b>에 하나다. 그래서 여기서 지키는 것은 "고른 방이 하나라도 있으면
 * 등록이 있다"와 "하나도 없으면 등록이 없다" 둘뿐이고, 그 사이에서 방을 바꾸는 것은 등록을 건드리지
 * 않는다.
 */
class ReplaceIntegrationRoomsTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private final InMemoryIntegrationTeams teams = IntegrationFixture.teamOwnedBy(USER_ID);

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

    private final InMemoryPolledRooms polledRooms = new InMemoryPolledRooms();
    private final ReplaceIntegrationRooms replace = replaceWith(gateway);

    /**
     * 뺀 방의 읽기 상태(차례·지문·보내지 않은 글)를 지운다. 남겨 두면 뺀 방의 글이 한 번 더 실리고, 다시
     * 골랐을 때 그 사이의 글까지 가져온다 — 사용자가 고르지 않았던 동안의 글이다.
     */
    @Test
    void forgetsThePollingStateOfRoomsTheUserDropped() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"), new IntegrationRoom("room-2", "잡담"));
        polledRooms.track(connectionId, USER_ID, WEBEX, "room-1");
        polledRooms.track(connectionId, USER_ID, WEBEX, "room-2");
        polledRooms.outbox.put(
                UUID.randomUUID(), new PolledMessage(UUID.randomUUID(), connectionId, "room-2", "p1#0", "글", NOW, NOW));

        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1"));

        assertThat(polledRooms.states.keySet())
                .extracting(InMemoryPolledRooms.Key::externalRoomId)
                .containsExactly("room-1");
        assertThat(polledRooms.outbox).isEmpty();
    }

    /**
     * 방을 처음 고르면 등록이 하나 생긴다. 방을 바꾸는 것은 등록과 상관이 없다 — 등록이 어느 방을
     * 가리키지 않으므로 다시 걸면 제공자 쪽에 등록이 둘 생기고 메시지 하나가 두 번 배달된다.
     */
    @Test
    void registersOneSubscriptionForTheWholeConnectionNoMatterWhichRoomsAreChosen() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"), new IntegrationRoom("room-2", "잡담"));
        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1"));

        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-2"));
        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1", "room-2"));

        assertThat(gateway.subscribed).containsExactly("hook-1");
        assertThat(gateway.unsubscribed).isEmpty();
        assertThat(subscriptions.findAllByConnectionId(connectionId)).hasSize(1);
    }

    /**
     * 방을 전부 빼는 것이 사용자가 수집을 멈추는 유일한 경로다. 등록을 남겨 두면 저장은 안 되지만
     * 제공자는 계속 보내 오고 우리는 계속 본문을 부른다.
     */
    @Test
    void removesTheSubscriptionWhenTheUserDropsEveryRoom() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));
        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1"));

        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of());

        assertThat(gateway.unsubscribed).containsExactly("hook-1");
        assertThat(subscriptions.findAllByConnectionId(connectionId)).isEmpty();
    }

    /** 멈췄다 다시 고르면 등록이 새로 걸린다. 비밀값도 새로 만들어지므로 옛 등록은 되살아나지 않는다. */
    @Test
    void registersAgainWhenTheUserChoosesRoomsAfterDroppingThemAll() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));
        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1"));
        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of());

        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1"));

        assertThat(gateway.subscribed).containsExactly("hook-1", "hook-2");
        assertThat(subscriptions.findAllByConnectionId(connectionId))
                .extracting(MessageSubscription::externalSubscriptionId)
                .containsExactly("hook-2");
    }

    /** 고른 방이 없는데 등록도 없으면 맞출 것이 없다. 제공자를 두들길 이유가 없다. */
    @Test
    void doesNotCallTheProviderWhenNothingIsChosenAndNothingIsRegistered() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));

        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of());

        assertThat(gateway.subscribed).isEmpty();
        assertThat(gateway.unsubscribed).isEmpty();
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

        assertThat(replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1")))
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
        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1"));
        gateway.failure = new MessageSubscriptionFailedException("webhook removal answered 503");

        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of());

        assertThat(rooms.byConnection.get(connectionId)).isEmpty();
        assertThat(subscriptions.findAllByConnectionId(connectionId)).isEmpty();
    }

    /**
     * 설치 단위로 이미 모든 메시지를 보내 주는 제공자에게는 어댑터가 없다. 걸 것이 없다는 뜻이지 오류가
     * 아니므로 선택은 그대로 저장된다.
     */
    @Test
    void savesTheSelectionForAProviderWithNoSubscriptionAdapter() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));
        ReplaceIntegrationRooms withoutAdapter = replaceWith();

        withoutAdapter.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1"));

        assertThat(rooms.byConnection.get(connectionId)).containsExactly(new IntegrationRoom("room-1", "Sprint 0"));
        assertThat(subscriptions.findAllByConnectionId(connectionId)).isEmpty();
    }

    /**
     * 어댑터는 제공자마다 하나씩이다. 하나를 모든 제공자에 쓰면 Webex 웹훅을 만드는 어댑터가 다른
     * 제공자의 연동을 저장할 때도 불려 나가 그 제공자에게 엉뚱한 등록을 건다.
     */
    @Test
    void leavesAConnectionAloneWhenTheOnlyAdapterBelongsToAnotherProvider() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));
        gateway.providerKey = IntegrationFixture.DISCORD;

        replaceWith(gateway).replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1"));

        assertThat(gateway.subscribed).isEmpty();
        assertThat(rooms.byConnection.get(connectionId)).containsExactly(new IntegrationRoom("room-1", "Sprint 0"));
    }

    /** 상한까지는 그대로 저장된다. 경계에서 하나 모자라게 막으면 무료 사용자가 약속받은 자리를 잃는다. */
    @Test
    void savesExactlyAsManyRoomsAsTheLimitAllows() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(
                new IntegrationRoom("room-1", "Sprint 0"),
                new IntegrationRoom("room-2", "잡담"),
                new IntegrationRoom("room-3", "공지"));

        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1", "room-2", "room-3"));

        assertThat(rooms.byConnection.get(connectionId)).hasSize(3);
    }

    /**
     * 넘은 요청은 저장되지 않으므로 제공자에게 물을 이유가 없다. 먼저 막아야 외부 호출도, 토큰 갱신도
     * 일어나지 않는다.
     */
    @Test
    void refusesOneRoomOverTheLimitBeforeAskingTheProvider() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));
        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-1", "Sprint 0")));

        assertThatThrownBy(() -> replace.replace(
                        USER_ID,
                        IntegrationFixture.TEAM_ID,
                        connectionId,
                        List.of("room-1", "room-2", "room-3", "room-4")))
                .isInstanceOf(PlanLimitExceededException.class)
                .hasMessage("연동마다 대화방을 최대 3개까지 선택할 수 있어요.")
                .extracting(thrown -> ((PlanLimitExceededException) thrown).limit())
                .isEqualTo(PlanLimit.INTEGRATION_ROOM_LIMIT);
        assertThat(roomLookup.asked).as("제공자를 부르지 않는다").isNull();
        assertThat(rooms.byConnection.get(connectionId))
                .as("막힌 요청은 있던 선택을 건드리지 않는다")
                .containsExactly(new IntegrationRoom("room-1", "Sprint 0"));
        assertThat(gateway.subscribed).isEmpty();
    }

    /** 같은 방을 두 번 보냈다고 두 자리를 차지하지 않는다. 저장되는 것도 하나다. */
    @Test
    void countsARoomSentTwiceOnlyOnce() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(
                new IntegrationRoom("room-1", "Sprint 0"),
                new IntegrationRoom("room-2", "잡담"),
                new IntegrationRoom("room-3", "공지"));

        replace.replace(
                USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1", "room-2", "room-3", "room-1"));

        assertThat(rooms.byConnection.get(connectionId)).hasSize(3);
    }

    private ReplaceIntegrationRooms replaceWith(MessageSubscriptionGateway... gateways) {
        return new ReplaceIntegrationRooms(
                new ListIntegrationRooms(connections, rooms, roomLookup, refresh, teams),
                new IntegrationRoomQuota(3),
                rooms,
                connections,
                refresh,
                subscriptions,
                List.of(gateways),
                polledRooms,
                teams);
    }

    private UUID connect() {
        return connections
                .save(IntegrationConnection.connect(
                        USER_ID, IntegrationFixture.TEAM_ID, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW))
                .id();
    }
}
