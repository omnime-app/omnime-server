package com.jaeychoi.omnime.domain.integration.team;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.TEAM_ID;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.authorization.IntegrationQuota;
import com.jaeychoi.omnime.domain.integration.connection.DisconnectIntegration;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectReason;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.poll.InMemoryPolledRooms;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;

/** 모임 수명이 연동에 미치는 일 — 해제 요청은 커밋 뒤에 제공자 쪽까지 마치고, 되살리기는 주기 읽기 상태만 지운다. */
class DetachTeamIntegrationsTest {

    private static final Instant NOW = Instant.parse("2026-10-05T00:00:00Z");
    private static final UUID OWNER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryRooms rooms = new IntegrationFixture.InMemoryRooms();
    private final IntegrationFixture.InMemoryConnections connections =
            new IntegrationFixture.InMemoryConnections(rooms);
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();
    private final InMemoryIntegrationTeams teams = IntegrationFixture.teamOwnedBy(OWNER_ID);
    private final InMemoryPolledRooms polledRooms = new InMemoryPolledRooms();
    /** 커밋을 흉내 낸다 — 시험이 {@link #commit()}을 부르기 전까지 미뤄 둔다. */
    private final List<Runnable> afterCommit = new ArrayList<>();

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final DisconnectIntegration disconnect = new DisconnectIntegration(
            connections,
            oauth,
            teams,
            new RefreshIntegrationConnection(connections, oauth, Duration.ofMinutes(5), clock),
            new IntegrationFixture.InMemoryMessageSubscriptions(),
            List.of());
    private final DetachTeamIntegrations detach =
            new DetachTeamIntegrations(connections, polledRooms, disconnect, afterCommit::add, clock);

    @Test
    void ownerChangeRequestsDisconnectAndStopsReceivingAtOnce() {
        IntegrationConnection connection = connect();

        detach.ownerChanged(TEAM_ID);

        IntegrationConnection requested = connections.saved.get(connection.id());
        assertThat(requested.disconnectReason()).isEqualTo(IntegrationDisconnectReason.OWNER_CHANGED);
        // 적힌 순간 받지 않고, 한도에서 빠진다. 제공자 쪽은 아직이다.
        assertThat(connections.findAllSelectingRoom(WEBEX, "room-1")).isEmpty();
        assertThat(new IntegrationQuota(connections, 2).used(OWNER_ID)).isZero();
        assertThat(oauth.revoked).isEmpty();
    }

    @Test
    void theProviderSideIsFinishedAfterCommit() {
        connect();

        detach.ended(TEAM_ID);
        commit();

        assertThat(connections.saved).isEmpty();
        assertThat(oauth.revoked).containsExactly("access-1");
    }

    @Test
    void purgeRequestsDisconnectWithItsReason() {
        IntegrationConnection connection = connect();

        detach.purged(TEAM_ID);

        assertThat(connections.saved.get(connection.id()).disconnectReason())
                .isEqualTo(IntegrationDisconnectReason.TEAM_PURGED);
    }

    /** 되살리면 다시 읽되, 멈춘 동안의 글은 가져오지 않는다(처음 보는 방). */
    @Test
    void restoreForgetsThePollingStateSoPausedPostsAreNotFetched() {
        IntegrationConnection connection = connect();
        polledRooms.track(connection.id(), OWNER_ID, WEBEX, "room-1");

        detach.restored(TEAM_ID);

        assertThat(polledRooms.states).isEmpty();
        assertThat(connections.saved.get(connection.id()).disconnectRequested()).isFalse();
    }

    @Test
    void aTeamWithoutConnectionsHasNothingToDo() {
        detach.ownerChanged(TEAM_ID);

        assertThat(afterCommit).isEmpty();
    }

    private IntegrationConnection connect() {
        IntegrationConnection connection = connections.save(IntegrationConnection.connect(
                OWNER_ID, TEAM_ID, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW));
        rooms.replaceAll(connection.id(), List.of(new IntegrationRoom("room-1", "general")));
        return connection;
    }

    private void commit() {
        afterCommit.forEach(Runnable::run);
        afterCommit.clear();
    }
}
