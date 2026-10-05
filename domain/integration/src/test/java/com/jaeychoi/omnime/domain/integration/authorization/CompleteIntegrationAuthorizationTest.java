package com.jaeychoi.omnime.domain.integration.authorization;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.DISCORD;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokensInstalledInto;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccountLookup;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationAutomationMode;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokenExchangeFailedException;
import com.jaeychoi.omnime.domain.integration.team.InMemoryIntegrationTeams;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeamStatus;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

class CompleteIntegrationAuthorizationTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private final InMemoryIntegrationTeams teams = IntegrationFixture.teamOwnedBy(USER_ID);

    private final IntegrationFixture.InMemoryProviders providers = new IntegrationFixture.InMemoryProviders();
    private final IntegrationFixture.InMemoryAuthorizationRequests requests =
            new IntegrationFixture.InMemoryAuthorizationRequests();
    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.StubOAuth oauth = new IntegrationFixture.StubOAuth();
    private boolean accountLookupFails;

    /** 제공자가 돌려줄 신원. 워크스페이스를 바꿔 가며 연동하는 테스트가 여기를 바꾼다. */
    private IntegrationIdentity account = identity();

    private final IntegrationAccountLookup accounts = (providerKey, accessToken) -> {
        if (accountLookupFails) {
            throw new IntegrationTokenExchangeFailedException(providerKey + " account endpoint answered 401");
        }
        return account;
    };

    private final CompleteIntegrationAuthorization complete = new CompleteIntegrationAuthorization(
            providers,
            requests,
            oauth,
            accounts,
            connections,
            new IntegrationQuota(connections, 2),
            teams,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void startedFlow() {
        requests.save(new AuthorizationRequest(
                "state-1", USER_ID, IntegrationFixture.TEAM_ID, WEBEX, NOW.plus(Duration.ofMinutes(10))));
    }

    @Test
    void storesTheConnectionWithExpiriesTakenFromTheTokenResponse() {
        IntegrationConnection connection = complete.complete(WEBEX, "code-1", "state-1");

        assertThat(connection.status()).isEqualTo(IntegrationConnectionStatus.CONNECTED);
        assertThat(connection.externalAccountId()).isEqualTo("webex-user-1");
        assertThat(connection.accessToken()).isEqualTo("access-1");
        assertThat(connection.accessTokenExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(14)));
        assertThat(connection.refreshTokenExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(90)));
        assertThat(connections.saved).hasSize(1);
    }

    /**
     * Slack 토큰은 워크스페이스 하나에만 통한다. 계정을 보지 않고 제공자만 보면 두 번째 워크스페이스가
     * 첫 번째를 덮어쓰고, 앞의 워크스페이스는 읽을 방법이 사라진다.
     */
    @Test
    void addsARowForEachAccountOfTheSameProvider() {
        account = new IntegrationIdentity("T1:U1", null, "회사");
        complete.complete(WEBEX, "code-1", "state-1");

        requests.save(new AuthorizationRequest(
                "state-2", USER_ID, IntegrationFixture.TEAM_ID, WEBEX, NOW.plus(Duration.ofMinutes(10))));
        account = new IntegrationIdentity("T2:U1", null, "사이드");
        complete.complete(WEBEX, "code-2", "state-2");

        assertThat(connections.saved.values())
                .extracting(IntegrationConnection::externalAccountId, IntegrationConnection::accountLabel)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("T1:U1", "회사"),
                        org.assertj.core.groups.Tuple.tuple("T2:U1", "사이드"));
    }

    /** 같은 계정을 다시 연동하면 행이 늘지 않는다. id가 바뀌면 앱이 다른 연동으로 보기 때문이다. */
    @Test
    void replacesTheRowWhenTheSameAccountIsConnectedAgain() {
        account = new IntegrationIdentity("T1:U1", null, "회사");
        IntegrationConnection first = complete.complete(WEBEX, "code-1", "state-1");

        requests.save(new AuthorizationRequest(
                "state-2", USER_ID, IntegrationFixture.TEAM_ID, WEBEX, NOW.plus(Duration.ofMinutes(10))));
        oauth.exchanged = tokens("access-9", "refresh-9");
        IntegrationConnection again = complete.complete(WEBEX, "code-2", "state-2");

        assertThat(connections.saved).hasSize(1);
        assertThat(again.id()).isEqualTo(first.id());
        assertThat(again.accessToken()).isEqualTo("access-9");
    }

    /**
     * Discord 봇은 서버(길드)마다 따로 들어간다. 계정만 보고 묶으면 서버를 둘 붙여도 연동이 하나여서
     * 어느 서버가 붙어 있는지 알 수 없고, 두 번째 설치가 첫 번째 서버의 채널을 화면에서 지운다.
     */
    @Test
    void addsARowForEachInstallationTargetOfTheSameAccount() {
        requests.save(new AuthorizationRequest(
                "state-d1", USER_ID, IntegrationFixture.TEAM_ID, DISCORD, NOW.plus(Duration.ofMinutes(10))));
        account = new IntegrationIdentity("382178095823716364", null, "최재용");
        oauth.exchanged = tokensInstalledInto("access-1", "guild-1", "소마고치");
        complete.complete(DISCORD, "code-1", "state-d1");

        requests.save(new AuthorizationRequest(
                "state-d2", USER_ID, IntegrationFixture.TEAM_ID, DISCORD, NOW.plus(Duration.ofMinutes(10))));
        oauth.exchanged = tokensInstalledInto("access-2", "guild-2", "Omnime");
        complete.complete(DISCORD, "code-2", "state-d2");

        assertThat(connections.saved.values())
                .as("같은 Discord 계정이라도 서버가 다르면 연동이 다르다")
                .extracting(IntegrationConnection::externalAccountId, IntegrationConnection::accountLabel)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("guild-1", "소마고치"),
                        org.assertj.core.groups.Tuple.tuple("guild-2", "Omnime"));
    }

    /** 같은 서버를 다시 붙이면 재동의다. 봇은 이미 그 서버에 있으므로 행이 늘어날 이유가 없다. */
    @Test
    void replacesTheSameInstallationTargetInsteadOfAddingARow() {
        requests.save(new AuthorizationRequest(
                "state-d1", USER_ID, IntegrationFixture.TEAM_ID, DISCORD, NOW.plus(Duration.ofMinutes(10))));
        account = new IntegrationIdentity("382178095823716364", null, "최재용");
        oauth.exchanged = tokensInstalledInto("access-1", "guild-1", "소마고치");
        IntegrationConnection first = complete.complete(DISCORD, "code-1", "state-d1");

        requests.save(new AuthorizationRequest(
                "state-d2", USER_ID, IntegrationFixture.TEAM_ID, DISCORD, NOW.plus(Duration.ofMinutes(10))));
        // 같은 서버에 다른 Discord 계정으로 다시 붙였다. 읽을 수 있는 것을 정하는 것은 봇이지 동의한
        // 사람이 아니므로 이것은 새 연동이 아니라 같은 연동의 재동의다.
        account = new IntegrationIdentity("999999999999999999", null, "다른 계정");
        oauth.exchanged = tokensInstalledInto("access-9", "guild-1", "소마고치");
        IntegrationConnection again = complete.complete(DISCORD, "code-2", "state-d2");

        assertThat(connections.saved).hasSize(1);
        assertThat(again.id()).isEqualTo(first.id());
        assertThat(again.accessToken()).isEqualTo("access-9");
    }

    /**
     * 설치 대상을 주지 않는 제공자는 그대로다. Webex·Slack의 토큰 응답에는 이 값이 없으므로 연동은
     * 지금처럼 {@link IntegrationAccountLookup}이 확인한 계정으로 특정된다.
     */
    @Test
    void keepsUsingTheAccountIdentityWhenTheTokenResponseNamesNoInstallation() {
        account = new IntegrationIdentity("T1:U1", null, "회사");

        IntegrationConnection connection = complete.complete(WEBEX, "code-1", "state-1");

        assertThat(oauth.exchanged.installation()).isNull();
        assertThat(connection.externalAccountId()).isEqualTo("T1:U1");
        assertThat(connection.accountLabel()).isEqualTo("회사");
    }

    /** 같은 콜백을 두 번 보내도 두 번째는 통과하지 못한다. */
    @Test
    void usesTheStateOnlyOnce() {
        complete.complete(WEBEX, "code-1", "state-1");

        assertThatThrownBy(() -> complete.complete(WEBEX, "code-1", "state-1"))
                .isInstanceOf(InvalidAuthorizationStateException.class);
        assertThat(connections.saved).hasSize(1);
    }

    /**
     * 콜백에는 로그인 토큰이 없다. 연동의 주인은 흐름을 시작할 때 state에 묶어 둔 사용자여야 한다 —
     * 여기서 틀리면 남의 계정에 연동이 붙는다.
     */
    @Test
    void attachesTheConnectionToTheUserBoundToTheState() {
        IntegrationConnection connection = complete.complete(WEBEX, "code-1", "state-1");

        assertThat(connection.userId()).isEqualTo(USER_ID);
    }

    @Test
    void refusesAStateStartedForAnotherProvider() {
        requests.save(new AuthorizationRequest(
                "state-2", USER_ID, IntegrationFixture.TEAM_ID, "slack", NOW.plus(Duration.ofMinutes(10))));

        assertThatThrownBy(() -> complete.complete(WEBEX, "code-1", "state-2"))
                .isInstanceOf(InvalidAuthorizationStateException.class);
    }

    @Test
    void refusesAnExpiredState() {
        requests.save(
                new AuthorizationRequest("state-3", USER_ID, IntegrationFixture.TEAM_ID, WEBEX, NOW.minusSeconds(1)));

        assertThatThrownBy(() -> complete.complete(WEBEX, "code-1", "state-3"))
                .isInstanceOf(InvalidAuthorizationStateException.class);
    }

    @Test
    void refusesAnUnknownState() {
        assertThatThrownBy(() -> complete.complete(WEBEX, "code-1", "never-issued"))
                .isInstanceOf(InvalidAuthorizationStateException.class);
    }

    /** 재동의는 새 연동을 만들지 않는다. id가 바뀌면 앱이 다른 연동으로 본다. */
    @Test
    void reconnectingReplacesTheExistingConnectionInPlace() {
        IntegrationConnection first = complete.complete(WEBEX, "code-1", "state-1");
        connections.save(first.needingReconsent());

        requests.save(new AuthorizationRequest(
                "state-9", USER_ID, IntegrationFixture.TEAM_ID, WEBEX, NOW.plus(Duration.ofMinutes(10))));
        oauth.exchanged = tokens("access-9", "refresh-9");

        IntegrationConnection again = complete.complete(WEBEX, "code-9", "state-9");

        assertThat(again.id()).isEqualTo(first.id());
        assertThat(again.status()).isEqualTo(IntegrationConnectionStatus.CONNECTED);
        assertThat(again.accessToken()).isEqualTo("access-9");
        assertThat(connections.saved).hasSize(1);
    }

    /** 계정을 확인하지 못하면 연동을 만들지 않는다. 누구 것인지 모르는 토큰을 저장해 둘 이유가 없다. */
    @Test
    void doesNotStoreAConnectionWhenTheAccountLookupFails() {
        accountLookupFails = true;

        assertThatThrownBy(() -> complete.complete(WEBEX, "code-1", "state-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
        assertThat(connections.saved).isEmpty();
    }

    /**
     * <b>다시 연결하는 것은 세지 않는다.</b> 같은 계정을 다시 붙이면 이미 있던 행을 갈아 끼우는
     * 것이라 개수가 늘지 않는다 — 상한에 걸려 재연결을 못 하면 토큰이 죽은 연동에서 빠져나올 길이
     * 없어진다.
     */
    @Test
    void doesNotCountReconnectingTheSameAccount() {
        CompleteIntegrationAuthorization limited = new CompleteIntegrationAuthorization(
                providers,
                requests,
                oauth,
                accounts,
                connections,
                new IntegrationQuota(connections, 1),
                teams,
                Clock.fixed(NOW, ZoneOffset.UTC));
        limited.complete(WEBEX, "code-1", "state-1");

        requests.save(new AuthorizationRequest(
                "state-2", USER_ID, IntegrationFixture.TEAM_ID, WEBEX, NOW.plus(Duration.ofMinutes(10))));

        assertThatCode(() -> limited.complete(WEBEX, "code-2", "state-2")).doesNotThrowAnyException();
        assertThat(connections.saved).hasSize(1);
    }

    /**
     * <b>기다린다고 풀리지 않는 상한이다.</b> 지금 붙어 있는 개수가 조건이라, 사용자가 할 일은 하나를
     * 빼거나 구독하는 것뿐이다.
     */
    @Test
    void refusesOneMoreConnectionOverTheLimit() {
        CompleteIntegrationAuthorization limited = new CompleteIntegrationAuthorization(
                providers,
                requests,
                oauth,
                accounts,
                connections,
                new IntegrationQuota(connections, 1),
                teams,
                Clock.fixed(NOW, ZoneOffset.UTC));
        limited.complete(WEBEX, "code-1", "state-1");

        requests.save(new AuthorizationRequest(
                "state-d1", USER_ID, IntegrationFixture.TEAM_ID, DISCORD, NOW.plus(Duration.ofMinutes(10))));
        account = new IntegrationIdentity("382178095823716364", null, "최재용");
        oauth.exchanged = tokensInstalledInto("access-2", "guild-1", "소마고치");

        assertThatThrownBy(() -> limited.complete(DISCORD, "code-2", "state-d1"))
                .isInstanceOf(PlanLimitExceededException.class)
                .extracting(failure -> ((PlanLimitExceededException) failure).limit())
                .isEqualTo(PlanLimit.INTEGRATION_LIMIT);
    }

    /** 연동은 시작할 때 적어 둔 모임에 붙고, 저장은 모임장·진행 중 확인과 같은 잠금 안에서 한다. */
    @Test
    void attachesTheConnectionToTheTeamInsideTheOwnerLock() {
        IntegrationConnection connection = complete.complete(WEBEX, "code-1", "state-1");

        assertThat(connection.teamId()).isEqualTo(IntegrationFixture.TEAM_ID);
        assertThat(connection.automationMode()).isEqualTo(IntegrationAutomationMode.MANUAL);
        assertThat(teams.lockedWork).isEqualTo(1);
    }

    /** 로그인하는 사이 모임장을 넘겼으면 붙지 않는다. */
    @Test
    void refusesWhenTheUserIsNoLongerTheOwner() {
        teams.transfer(IntegrationFixture.TEAM_ID, UUID.randomUUID());

        assertThatThrownBy(() -> complete.complete(WEBEX, "code-1", "state-1"))
                .isInstanceOf(InMemoryIntegrationTeams.NotOwner.class);
        assertThat(connections.saved).isEmpty();
    }

    @Test
    void refusesWhenTheTeamEndedMeanwhile() {
        teams.status(IntegrationFixture.TEAM_ID, IntegrationTeamStatus.ARCHIVED);

        assertThatThrownBy(() -> complete.complete(WEBEX, "code-1", "state-1"))
                .isInstanceOf(InMemoryIntegrationTeams.NotActive.class);
        assertThat(connections.saved).isEmpty();
    }

    /** 같은 계정을 다른 모임에 붙이면 연동이 하나 더 생긴다(규칙 R3). 같은 모임이면 토큰만 새로. */
    @Test
    void theSameAccountInAnotherTeamIsAnotherConnection() {
        UUID otherTeam = UUID.randomUUID();
        teams.add(otherTeam, USER_ID, IntegrationTeamStatus.ACTIVE);
        complete.complete(WEBEX, "code-1", "state-1");
        requests.save(new AuthorizationRequest("state-2", USER_ID, otherTeam, WEBEX, NOW.plus(Duration.ofMinutes(10))));

        complete.complete(WEBEX, "code-2", "state-2");

        assertThat(connections.saved.values())
                .extracting(IntegrationConnection::teamId)
                .containsExactlyInAnyOrder(IntegrationFixture.TEAM_ID, otherTeam);
    }
}
