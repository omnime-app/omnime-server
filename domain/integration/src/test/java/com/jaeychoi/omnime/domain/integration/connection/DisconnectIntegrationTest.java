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
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionFailedException;
import com.jaeychoi.omnime.domain.integration.team.InMemoryIntegrationTeams;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeamStatus;

class DisconnectIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID MEMBER_ID = UUID.randomUUID();

    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();
    private final InMemoryIntegrationTeams teams = IntegrationFixture.teamOwnedBy(USER_ID);
    private final IntegrationFixture.InMemoryMessageSubscriptions subscriptions =
            new IntegrationFixture.InMemoryMessageSubscriptions();
    private final IntegrationFixture.RecordingSubscriptionGateway gateway =
            new IntegrationFixture.RecordingSubscriptionGateway();
    private final DisconnectIntegration disconnect = new DisconnectIntegration(
            connections,
            oauth,
            teams,
            new RefreshIntegrationConnection(
                    connections, oauth, Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC)),
            subscriptions,
            List.of(gateway));

    @Test
    void unsubscribesRevokesAndDeletesTheConnection() {
        IntegrationConnection connection = connect(TEAM_ID);
        subscriptions.saveAll(List.of(MessageSubscription.create(connection.id(), "hook-1", "secret")));

        disconnect.disconnect(USER_ID, TEAM_ID, connection.id());

        assertThat(gateway.unsubscribed).containsExactly("hook-1");
        assertThat(oauth.revoked).containsExactly("access-1");
        assertThat(connections.saved).isEmpty();
    }

    /** 제공자가 응답하지 않아도 끊겠다는 뜻이 이긴다. */
    @Test
    void deletesEvenWhenTheProviderSubscriptionCannotBeRemoved() {
        IntegrationConnection connection = connect(TEAM_ID);
        subscriptions.saveAll(List.of(MessageSubscription.create(connection.id(), "hook-1", "secret")));
        gateway.failure = new MessageSubscriptionFailedException("down");

        disconnect.disconnect(USER_ID, TEAM_ID, connection.id());

        assertThat(connections.saved).isEmpty();
    }

    /** 멤버는 보기만 한다(10/05 정함 Q1). */
    @Test
    void onlyTheTeamOwnerDisconnects() {
        teams.join(TEAM_ID, MEMBER_ID);
        IntegrationConnection connection = connect(TEAM_ID);

        assertThatThrownBy(() -> disconnect.disconnect(MEMBER_ID, TEAM_ID, connection.id()))
                .isInstanceOf(InMemoryIntegrationTeams.NotOwner.class);
        assertThat(connections.saved).hasSize(1);
    }

    /** 경로의 모임과 연동의 모임이 다르면 없는 연동이다. */
    @Test
    void refusesAConnectionOfAnotherTeam() {
        UUID otherTeam = UUID.randomUUID();
        teams.add(otherTeam, USER_ID, IntegrationTeamStatus.ACTIVE);
        IntegrationConnection connection = connect(otherTeam);

        assertThatThrownBy(() -> disconnect.disconnect(USER_ID, TEAM_ID, connection.id()))
                .isInstanceOf(IntegrationConnectionNotFoundException.class);
        assertThat(connections.saved).hasSize(1);
    }

    /** 모임 수명이 적은 해제 요청을 작업이 마친다. 요청이 없는 줄은 건드리지 않는다. */
    @Test
    void completesOnlyRequestedDisconnects() {
        IntegrationConnection requested = connect(TEAM_ID);
        UUID otherTeam = UUID.randomUUID();
        IntegrationConnection untouched = connect(otherTeam);
        connections.requestDisconnectByTeamId(TEAM_ID, IntegrationDisconnectReason.OWNER_CHANGED, NOW);

        int done = disconnect.completeRequested(100);

        assertThat(done).isEqualTo(1);
        assertThat(connections.saved).containsOnlyKeys(untouched.id());
        assertThat(oauth.revoked).containsExactly("access-1");
        assertThat(disconnect.completeRequested(requested.id())).isFalse();
    }

    private IntegrationConnection connect(UUID teamId) {
        return connections.save(IntegrationConnection.connect(
                USER_ID, teamId, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW));
    }
}
