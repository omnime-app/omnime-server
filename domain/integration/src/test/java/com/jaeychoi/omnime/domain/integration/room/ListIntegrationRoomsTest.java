package com.jaeychoi.omnime.domain.integration.room;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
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
import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationNeedsReconsentException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.poll.InMemoryPolledRooms;
import com.jaeychoi.omnime.domain.integration.team.InMemoryIntegrationTeams;

/**
 * 방 목록은 제공자가 소유하고 우리는 선택만 들고 있다. 그 경계에서 무엇을 저장하고 무엇을 저장하지
 * 않는지를 고정한다.
 */
class ListIntegrationRoomsTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private final InMemoryIntegrationTeams teams = IntegrationFixture.teamOwnedBy(USER_ID);

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.InMemoryRooms rooms = new IntegrationFixture.InMemoryRooms();
    private final IntegrationFixture.StubRoomLookup roomLookup = new IntegrationFixture.StubRoomLookup();
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();

    private final RefreshIntegrationConnection refresh = new RefreshIntegrationConnection(
            connections, oauth, Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC));

    private final ListIntegrationRooms list = new ListIntegrationRooms(connections, rooms, roomLookup, refresh, teams);

    private final ReplaceIntegrationRooms replace = new ReplaceIntegrationRooms(
            list,
            new IntegrationRoomQuota(3),
            rooms,
            connections,
            refresh,
            new IntegrationFixture.InMemoryMessageSubscriptions(),
            List.of(new IntegrationFixture.RecordingSubscriptionGateway()),
            new InMemoryPolledRooms(),
            teams);

    @Test
    void marksTheRoomsTheUserHasChosen() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"), new IntegrationRoom("room-2", "잡담"));
        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-2", "잡담")));

        assertThat(list.list(USER_ID, IntegrationFixture.TEAM_ID, connectionId))
                .containsExactly(
                        new IntegrationRoomSelection("room-1", "Sprint 0", false),
                        new IntegrationRoomSelection("room-2", "잡담", true));
    }

    /** 이름은 제공자 쪽에서 바뀐다. 맞춰 두지 않으면 앱이 "고른 방"만 그릴 때 옛 이름을 보여준다. */
    @Test
    void refreshesStoredRoomNamesFromTheProvider() {
        UUID connectionId = connect();
        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-1", "옛 이름")));
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "새 이름"));

        list.list(USER_ID, IntegrationFixture.TEAM_ID, connectionId);

        assertThat(rooms.byConnection.get(connectionId)).containsExactly(new IntegrationRoom("room-1", "새 이름"));
    }

    /**
     * 조회 한 번이 사용자의 선택을 지워 버리면, 제공자가 일시적으로 일부만 돌려준 날 되돌릴 방법이 없다.
     */
    @Test
    void keepsAChosenRoomTheProviderNoLongerReturns() {
        UUID connectionId = connect();
        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-1", "Sprint 0")));
        roomLookup.rooms = List.of();

        assertThat(list.list(USER_ID, IntegrationFixture.TEAM_ID, connectionId)).isEmpty();
        assertThat(rooms.byConnection.get(connectionId)).containsExactly(new IntegrationRoom("room-1", "Sprint 0"));
    }

    /**
     * 상한은 선택을 저장할 때만 본다. 상한이 생기기 전에 이미 더 많이 고른 연동이 목록 조회에서 막히면
     * 방을 뺄 화면조차 열지 못한다. 이름 맞추기도 그대로 된다.
     */
    @Test
    void listsAndRenamesAConnectionThatAlreadyHoldsMoreRoomsThanTheLimit() {
        UUID connectionId = connect();
        List<IntegrationRoom> stored = List.of(
                new IntegrationRoom("room-1", "옛 이름"),
                new IntegrationRoom("room-2", "잡담"),
                new IntegrationRoom("room-3", "공지"),
                new IntegrationRoom("room-4", "스터디"));
        rooms.replaceAll(connectionId, stored);
        roomLookup.rooms = List.of(
                new IntegrationRoom("room-1", "새 이름"),
                new IntegrationRoom("room-2", "잡담"),
                new IntegrationRoom("room-3", "공지"),
                new IntegrationRoom("room-4", "스터디"));

        assertThat(list.list(USER_ID, IntegrationFixture.TEAM_ID, connectionId))
                .extracting(IntegrationRoomSelection::selected)
                .containsExactly(true, true, true, true);
        assertThat(rooms.byConnection.get(connectionId))
                .hasSize(4)
                .first()
                .isEqualTo(new IntegrationRoom("room-1", "새 이름"));
    }

    /** 제공자가 토큰을 거절하면 갱신 거절과 결말이 같다. 재동의로 내린다. */
    @Test
    void movesToNeedsReconsentWhenTheProviderRejectsTheAccessToken() {
        UUID connectionId = connect();
        roomLookup.failure = new IntegrationAccessTokenRejectedException("401");

        assertThatThrownBy(() -> list.list(USER_ID, IntegrationFixture.TEAM_ID, connectionId))
                .isInstanceOf(IntegrationNeedsReconsentException.class);
        assertThat(connections.saved.get(connectionId).status()).isEqualTo(IntegrationConnectionStatus.NEEDS_RECONSENT);
    }

    /** 제공자가 잠깐 흔들린 것뿐이다. 멀쩡한 연동을 끊어 놓으면 안 된다. */
    @Test
    void leavesTheConnectionAloneWhenTheProviderIsUnavailable() {
        UUID connectionId = connect();
        roomLookup.failure = new IntegrationRoomsUnavailableException("503");

        assertThatThrownBy(() -> list.list(USER_ID, IntegrationFixture.TEAM_ID, connectionId))
                .isInstanceOf(IntegrationRoomsUnavailableException.class);
        assertThat(connections.saved.get(connectionId).status()).isEqualTo(IntegrationConnectionStatus.CONNECTED);
    }

    /**
     * 제공자에게 토큰만 넘기면 인가가 계정이 아니라 그 계정이 고른 공간에 걸리는 제공자(Discord)에서
     * 어느 공간의 방을 물어야 하는지 알 방법이 없다. 그 값은 연동 행에만 있으므로 연동을 통째로 넘긴다.
     */
    @Test
    void handsTheProviderTheConnectionWhoseRoomsWereAskedFor() {
        UUID connectionId = connect();

        list.list(USER_ID, IntegrationFixture.TEAM_ID, connectionId);

        assertThat(roomLookup.asked.id()).isEqualTo(connectionId);
        assertThat(roomLookup.asked.externalAccountId()).isEqualTo(identity().subject());
        assertThat(roomLookup.asked.accessToken()).isEqualTo("access-1");
    }

    @Test
    void refusesAnotherUsersConnection() {
        UUID connectionId = connect();

        assertThatThrownBy(() -> list.list(UUID.randomUUID(), IntegrationFixture.TEAM_ID, connectionId))
                .isInstanceOf(InMemoryIntegrationTeams.NotVisible.class);
    }

    /** 전체 교체다. 빈 목록은 아무것도 고르지 않았다는 뜻이고 그대로 반영된다. */
    @Test
    void replacingWithAnEmptyListClearsEveryChoice() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));
        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-1", "Sprint 0")));

        assertThat(replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of()))
                .containsExactly(new IntegrationRoomSelection("room-1", "Sprint 0", false));
        assertThat(rooms.byConnection.get(connectionId)).isEmpty();
    }

    /** 이름은 요청이 아니라 제공자에게서 온다. 제공자가 모르는 방은 이름을 알 수 없어 저장할 수도 없다. */
    @Test
    void ignoresRoomIdsTheProviderDidNotReturn() {
        UUID connectionId = connect();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));

        replace.replace(USER_ID, IntegrationFixture.TEAM_ID, connectionId, List.of("room-1", "someone-elses-room"));

        assertThat(rooms.byConnection.get(connectionId)).containsExactly(new IntegrationRoom("room-1", "Sprint 0"));
    }

    private UUID connect() {
        return connections
                .save(IntegrationConnection.connect(
                        USER_ID,
                        IntegrationFixture.TEAM_ID,
                        WEBEX,
                        identity(),
                        new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90)),
                        NOW))
                .id();
    }
}
