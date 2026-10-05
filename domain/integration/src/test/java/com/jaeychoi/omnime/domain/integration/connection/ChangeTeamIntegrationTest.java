package com.jaeychoi.omnime.domain.integration.connection;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.TEAM_ID;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.team.InMemoryIntegrationTeams;

class ChangeTeamIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-10-05T00:00:00Z");
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID MEMBER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();
    private final InMemoryIntegrationTeams teams = IntegrationFixture.teamOwnedBy(OWNER_ID);
    private final ChangeTeamIntegration change = new ChangeTeamIntegration(
            teams,
            connections,
            new RefreshIntegrationConnection(
                    connections, oauth, Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC)));

    /** 새 연동은 확인(MANUAL)으로 시작한다(10/05 정함 Q6). */
    @Test
    void aNewConnectionStartsManual() {
        assertThat(connect().automationMode()).isEqualTo(IntegrationAutomationMode.MANUAL);
    }

    @Test
    void theOwnerSwitchesTheConnectionToAutomatic() {
        IntegrationConnection connection = connect();

        IntegrationConnection changed =
                change.changeAutomation(OWNER_ID, TEAM_ID, connection.id(), IntegrationAutomationMode.AUTOMATIC);

        assertThat(changed.automationMode()).isEqualTo(IntegrationAutomationMode.AUTOMATIC);
        assertThat(connections.saved.get(connection.id()).automationMode())
                .isEqualTo(IntegrationAutomationMode.AUTOMATIC);
    }

    @Test
    void aMemberCannotChangeTheMode() {
        teams.join(TEAM_ID, MEMBER_ID);
        IntegrationConnection connection = connect();

        assertThatThrownBy(() -> change.changeAutomation(
                        MEMBER_ID, TEAM_ID, connection.id(), IntegrationAutomationMode.AUTOMATIC))
                .isInstanceOf(InMemoryIntegrationTeams.NotOwner.class);
        assertThatThrownBy(() -> change.refresh(MEMBER_ID, TEAM_ID, connection.id()))
                .isInstanceOf(InMemoryIntegrationTeams.NotOwner.class);
    }

    /** 해제를 기다리는 줄은 목록에서 빠지고 고칠 수도 없다. */
    @Test
    void aConnectionAwaitingDisconnectIsGone() {
        IntegrationConnection connection = connect();
        connections.requestDisconnectByTeamId(TEAM_ID, IntegrationDisconnectReason.OWNER_CHANGED, NOW);

        assertThatThrownBy(() -> change.changeAutomation(
                        OWNER_ID, TEAM_ID, connection.id(), IntegrationAutomationMode.AUTOMATIC))
                .isInstanceOf(IntegrationConnectionNotFoundException.class);
    }

    private IntegrationConnection connect() {
        return connections.save(IntegrationConnection.connect(
                OWNER_ID, TEAM_ID, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW));
    }
}
