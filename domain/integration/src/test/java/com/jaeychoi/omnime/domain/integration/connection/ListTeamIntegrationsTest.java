package com.jaeychoi.omnime.domain.integration.connection;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.TEAM_ID;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.authorization.IntegrationQuota;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomQuota;
import com.jaeychoi.omnime.domain.integration.team.InMemoryIntegrationTeams;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeamStatus;

/** 설정 › 연동은 내가 모임장인 모임만, 모임 화면은 멤버 누구나. */
class ListTeamIntegrationsTest {

    private static final Instant NOW = Instant.parse("2026-10-05T00:00:00Z");
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID MEMBER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryRooms rooms = new IntegrationFixture.InMemoryRooms();
    private final IntegrationFixture.InMemoryConnections connections =
            new IntegrationFixture.InMemoryConnections(rooms);
    private final InMemoryIntegrationTeams teams = IntegrationFixture.teamOwnedBy(OWNER_ID);
    private final ListTeamIntegrations list = new ListTeamIntegrations(
            teams,
            connections,
            rooms,
            new IntegrationQuota(connections, 2),
            new IntegrationRoomQuota(2),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void overviewGroupsMyConnectionsByTeamsIOwnIncludingEmptyOnes() {
        UUID emptyTeam = UUID.randomUUID();
        teams.add(emptyTeam, OWNER_ID, IntegrationTeamStatus.PENDING_DELETE);
        UUID someoneElses = UUID.randomUUID();
        teams.add(someoneElses, MEMBER_ID, IntegrationTeamStatus.ACTIVE);
        teams.join(someoneElses, OWNER_ID);
        IntegrationConnection mine = connect(OWNER_ID, TEAM_ID);
        connect(MEMBER_ID, someoneElses);

        IntegrationOverview overview = list.overview(OWNER_ID);

        assertThat(overview.used()).isEqualTo(1);
        assertThat(overview.limit()).isEqualTo(2);
        assertThat(overview.roomsPerIntegration()).isEqualTo(2);
        assertThat(overview.teams()).extracting(team -> team.team().id()).containsExactly(TEAM_ID, emptyTeam);
        assertThat(overview.teams().getFirst().connections())
                .extracting(integration -> integration.connection().id())
                .containsExactly(mine.id());
        assertThat(overview.teams().get(1).team().paused()).isTrue();
    }

    @Test
    void membersSeeTheTeamsConnectionsWithTheirRooms() {
        teams.join(TEAM_ID, MEMBER_ID);
        connect(OWNER_ID, TEAM_ID);

        TeamIntegrations seen = list.ofTeam(MEMBER_ID, TEAM_ID);

        assertThat(seen.connections()).hasSize(1);
        assertThat(seen.connections().getFirst().rooms()).containsExactly(new IntegrationRoom("room-1", "general"));
    }

    @Test
    void anEndedTeamShowsNoConnections() {
        connect(OWNER_ID, TEAM_ID);
        teams.status(TEAM_ID, IntegrationTeamStatus.ARCHIVED);

        assertThat(list.ofTeam(OWNER_ID, TEAM_ID).connections()).isEmpty();
    }

    @Test
    void outsidersCannotSeeIt() {
        assertThatThrownBy(() -> list.ofTeam(UUID.randomUUID(), TEAM_ID))
                .isInstanceOf(InMemoryIntegrationTeams.NotVisible.class);
    }

    private IntegrationConnection connect(UUID userId, UUID teamId) {
        IntegrationConnection connection = connections.save(IntegrationConnection.connect(
                userId, teamId, WEBEX, identity(), tokens("access-" + userId, "refresh-1"), NOW));
        rooms.replaceAll(connection.id(), List.of(new IntegrationRoom("room-1", "general")));
        return connection;
    }
}
