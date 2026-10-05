package com.jaeychoi.omnime.domain.integration.room;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.team.InMemoryIntegrationTeams;

/** 고른 방을 보여주는 화면이 제공자 사정에 흔들리지 않아야 한다. 이 조회는 외부를 부르지 않는다. */
class ListSelectedIntegrationRoomsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private final InMemoryIntegrationTeams teams = IntegrationFixture.teamOwnedBy(USER_ID);

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.InMemoryRooms rooms = new IntegrationFixture.InMemoryRooms();

    private final ListSelectedIntegrationRooms list = new ListSelectedIntegrationRooms(connections, rooms, teams);

    private IntegrationConnection connection;

    @BeforeEach
    void connected() {
        connection = connections.save(IntegrationConnection.connect(
                USER_ID,
                IntegrationFixture.TEAM_ID,
                WEBEX,
                IntegrationFixture.identity(),
                IntegrationFixture.tokens("access-1", "refresh-1"),
                java.time.Instant.parse("2026-08-29T00:00:00Z")));
    }

    @Test
    void returnsOnlyTheRoomsTheUserPicked() {
        rooms.replaceAll(connection.id(), List.of(new IntegrationRoom("room-1", "잡담")));

        List<IntegrationRoomSelection> selected = list.list(USER_ID, IntegrationFixture.TEAM_ID, connection.id());

        assertThat(selected).hasSize(1);
        assertThat(selected.getFirst().externalId()).isEqualTo("room-1");
        assertThat(selected.getFirst().name()).isEqualTo("잡담");
        assertThat(selected.getFirst().selected()).isTrue();
    }

    @Test
    void returnsNothingWhenNoneWerePicked() {
        assertThat(list.list(USER_ID, IntegrationFixture.TEAM_ID, connection.id()))
                .isEmpty();
    }

    /** 남의 연동을 id만 알아내 들여다볼 수 없어야 한다. */
    @Test
    void refusesAConnectionThatIsNotMine() {
        assertThatThrownBy(() -> list.list(UUID.randomUUID(), IntegrationFixture.TEAM_ID, connection.id()))
                .isInstanceOf(InMemoryIntegrationTeams.NotVisible.class);
    }
}
