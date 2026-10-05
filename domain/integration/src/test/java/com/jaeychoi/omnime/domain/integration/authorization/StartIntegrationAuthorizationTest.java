package com.jaeychoi.omnime.domain.integration.authorization;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.DISCORD;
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
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotAvailableException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.team.InMemoryIntegrationTeams;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeamStatus;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

class StartIntegrationAuthorizationTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private final InMemoryIntegrationTeams teams = IntegrationFixture.teamOwnedBy(USER_ID);

    private final IntegrationFixture.InMemoryProviders providers = new IntegrationFixture.InMemoryProviders();
    private final IntegrationFixture.InMemoryAuthorizationRequests requests =
            new IntegrationFixture.InMemoryAuthorizationRequests();
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();
    private final AuthorizationStateGenerator states = () -> "state-1";
    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();

    private final StartIntegrationAuthorization start = new StartIntegrationAuthorization(
            providers,
            requests,
            states,
            oauth,
            connections,
            new IntegrationQuota(connections, 1),
            teams,
            Duration.ofMinutes(10),
            Clock.fixed(NOW, ZoneOffset.UTC));

    /**
     * 콜백은 로그인 토큰 없이 서버로 온다. 그때 주인을 되찾는 단서가 state뿐이므로, 시작 시점에
     * 사용자·제공자와 함께 저장되어 있어야 한다.
     */
    @Test
    void storesTheStateAgainstTheUserAndProvider() {
        StartedAuthorization started = start.start(USER_ID, IntegrationFixture.TEAM_ID, WEBEX);

        assertThat(started.state()).isEqualTo("state-1");

        AuthorizationRequest stored = requests.saved.get("state-1");
        assertThat(stored.userId()).isEqualTo(USER_ID);
        assertThat(stored.providerKey()).isEqualTo(WEBEX);
        assertThat(stored.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
    }

    /**
     * 상한만큼 붙인 사용자는 인가 창이 열리기 전에 멈춘다. 완료 자리에서만 막으면 제공자 화면에서
     * 로그인과 승인을 다 한 뒤에야 "더 붙일 수 없다"를 듣는다.
     */
    @Test
    void refusesToStartWhenTheUserAlreadyHasAsManyConnectionsAsThePlanAllows() {
        connections.save(IntegrationConnection.connect(
                USER_ID, IntegrationFixture.TEAM_ID, DISCORD, identity(), tokens("a", "r"), NOW));

        assertThatThrownBy(() -> start.start(USER_ID, IntegrationFixture.TEAM_ID, WEBEX))
                .isInstanceOf(PlanLimitExceededException.class)
                .extracting(thrown -> ((PlanLimitExceededException) thrown).limit())
                .isEqualTo(PlanLimit.INTEGRATION_LIMIT);
        assertThat(requests.saved).isEmpty();
    }

    /**
     * 재동의가 필요한 연동을 되살리는 것은 개수를 늘리지 않는다. 이것까지 막으면 상한만큼 붙인
     * 사용자는 토큰이 죽은 연동을 지우고 다시 붙이는 수밖에 없고, 그러면 고른 대화방까지 잃는다.
     */
    @Test
    void letsTheUserReconnectAConnectionThatNeedsReconsentEvenAtTheLimit() {
        connections.save(IntegrationConnection.connect(
                        USER_ID, IntegrationFixture.TEAM_ID, WEBEX, identity(), tokens("a", "r"), NOW)
                .needingReconsent());

        assertThat(start.start(USER_ID, IntegrationFixture.TEAM_ID, WEBEX).state())
                .isEqualTo("state-1");
    }

    @Test
    void refusesAProviderThatIsNotInTheCatalog() {
        assertThatThrownBy(() -> start.start(USER_ID, IntegrationFixture.TEAM_ID, "telegram"))
                .isInstanceOf(IntegrationProviderNotFoundException.class);
        assertThat(requests.saved).isEmpty();
    }

    @Test
    void refusesAProviderThatIsNotAvailableYet() {
        assertThatThrownBy(() -> start.start(USER_ID, IntegrationFixture.TEAM_ID, "slack"))
                .isInstanceOf(IntegrationProviderNotAvailableException.class);
        assertThat(requests.saved).isEmpty();
    }

    /** 모임장만 붙인다(10/05 정함 Q1). 제공자 화면에 들어가기 전에 멈춘다. */
    @Test
    void onlyTheOwnerOfAnActiveTeamStarts() {
        UUID memberId = UUID.randomUUID();
        teams.join(IntegrationFixture.TEAM_ID, memberId);

        assertThatThrownBy(() -> start.start(memberId, IntegrationFixture.TEAM_ID, WEBEX))
                .isInstanceOf(InMemoryIntegrationTeams.NotOwner.class);
        teams.status(IntegrationFixture.TEAM_ID, IntegrationTeamStatus.PENDING_DELETE);
        assertThatThrownBy(() -> start.start(USER_ID, IntegrationFixture.TEAM_ID, WEBEX))
                .isInstanceOf(InMemoryIntegrationTeams.NotActive.class);
        assertThat(requests.saved).isEmpty();
    }

    /** 콜백이 붙일 모임을 알도록 state와 함께 적는다. */
    @Test
    void remembersTheTeamWithTheState() {
        start.start(USER_ID, IntegrationFixture.TEAM_ID, WEBEX);

        assertThat(requests.saved.get("state-1").teamId()).isEqualTo(IntegrationFixture.TEAM_ID);
    }
}
